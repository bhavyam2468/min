package dev.bhavyam.min.modules.spotify

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.KeyEvent
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.android.appremote.api.error.AuthenticationFailedException
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotify.android.appremote.api.error.UserNotAuthorizedException
import com.spotify.protocol.client.Subscription
import com.spotify.protocol.types.PlayerState
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.music.PlayerBackend
import dev.bhavyam.min.music.UpNext

/**
 * Always-warm Spotify playback backend ([PlayerBackend]): keeps [SpotifyAppRemote] bound to
 * Spotify while Music Mode is active (or Spotify is connected) so Android preserves Spotify's
 * process at launcher priority and Play starts instantly. Reconnects with exponential backoff and
 * falls back cleanly to Spotify Web API and media key wakeup if App Remote is unavailable.
 */
internal class WarmPlayer(
    private val host: ModuleHost,
    private val auth: SpotifyAuth,
    private val api: SpotifyApi,
    private val resolveQuery: (String) -> String?,
    private val liked: (trackId: String) -> Boolean,
    private val onLikeChanged: (trackId: String, liked: Boolean) -> Unit,
) : PlayerBackend {

    private val audio = host.context.getSystemService(AudioManager::class.java)
    private val listeners = ArrayList<() -> Unit>()

    @Volatile private var remote: SpotifyAppRemote? = null
    private var stateSub: Subscription<PlayerState>? = null
    @Volatile private var remotePaused: Boolean? = null

    private var warmRequested = false
    private var connecting = false
    private var backoffMs = INITIAL_BACKOFF_MS
    private val reconnect = Runnable { connectAppRemote(showAuth = false) }

    override val isConnected: Boolean get() = auth.isConnected || isAppRemoteConnected

    val isAppRemoteConnected: Boolean get() = remote?.isConnected == true

    init {
        auth.addListener {
            if (auth.isConnected) {
                connectAppRemote(showAuth = false)
            } else {
                disconnectRemote()
            }
            notifyListeners()
        }
    }

    override fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    override fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Silent App Remote bind so playback stays warm; never pops up a browser unprompted. */
    override fun connect() = connectAppRemote(showAuth = false)

    /** User-initiated App Remote authorization after OAuth succeeds, when Spotify is installed. */
    fun connectInteractive() = connectAppRemote(showAuth = true)

    override fun disconnect() {
        warmRequested = false
        disconnectRemote()
        auth.disconnect()
        notifyListeners()
    }

    override fun keepWarm(warm: Boolean) {
        warmRequested = warm
        if (warm || auth.isConnected) {
            if (!isAppRemoteConnected) connectAppRemote(showAuth = false)
        } else {
            disconnectRemote()
        }
    }

    override fun playUri(uri: String) = playUri(uri, shuffle = false)

    fun playUri(uri: String, shuffle: Boolean) {
        if (uri.startsWith(SEARCH_URI_PREFIX)) {
            val query = Uri.decode(uri.removePrefix(SEARCH_URI_PREFIX)).trim()
            if (query.isNotEmpty()) playQuery(query)
            return
        }
        val active = remote?.takeIf { it.isConnected }
        if (active != null) {
            val player = active.playerApi
            if (shuffle) player.setShuffle(true)
            player.play(uri).setErrorCallback {
                playViaWebOrIntent(uri, shuffle)
            }
            return
        }
        connectAppRemote(showAuth = false)
        playViaWebOrIntent(uri, shuffle)
    }

    override fun queueUri(uri: String) {
        val active = remote?.takeIf { it.isConnected }
        if (active != null) {
            active.playerApi.queue(uri).setErrorCallback {
                host.background.execute { api.queue(uri) }
            }
            return
        }
        host.background.execute { api.queue(uri) }
    }

    /** The song Spotify last said it is on, and whether it is liked: the synced library only knows the latest likes. */
    @Volatile private var heard: Pair<String, Boolean>? = null

    override fun isLiked(trackId: String) = heard?.takeIf { it.first == trackId }?.second ?: liked(trackId)

    /** Asks Spotify whether the song it is on is liked. */
    private fun askLiked(appRemote: SpotifyAppRemote, uri: String?) {
        val id = uri?.takeIf { it.startsWith(TRACK_URI) }?.removePrefix(TRACK_URI) ?: return
        appRemote.userApi.getLibraryState(uri).setResultCallback { state -> heard = id to state.isAdded }
    }

    /** Going to one skips up to it, so the rest of the queue is still there afterwards. */
    override fun upNext(onFound: (List<UpNext>) -> Unit) = host.background.execute {
        val found = api.upNext(UP_NEXT).mapIndexed { i, entry -> UpNext(entry.title, entry.subtitle) { repeat(i + 1) { next() } } }
        host.main.post { onFound(found) }
    }

    override fun toggleLike(trackId: String, onDone: (Boolean) -> Unit) {
        val cleanId = trackId.substringAfterLast(':')
        if (cleanId.isEmpty()) return
        val uri = "spotify:track:$cleanId"
        val active = remote?.takeIf { it.isConnected }
        if (active != null) {
            active.userApi.getLibraryState(uri)
                .setResultCallback { state ->
                    val next = !state.isAdded
                    val call = if (next) active.userApi.addToLibrary(uri) else active.userApi.removeFromLibrary(uri)
                    call.setResultCallback {
                        heard = cleanId to next
                        onLikeChanged(cleanId, next)
                        host.main.post { onDone(next) }
                    }.setErrorCallback {
                        toggleLikeViaWeb(cleanId, onDone)
                    }
                }
                .setErrorCallback {
                    toggleLikeViaWeb(cleanId, onDone)
                }
            return
        }
        toggleLikeViaWeb(cleanId, onDone)
    }

    override fun playPause() {
        val active = remote?.takeIf { it.isConnected }
        if (active != null) {
            val paused = remotePaused ?: !host.nowPlaying.isPlaying
            val call = if (paused) active.playerApi.resume() else active.playerApi.pause()
            call.setErrorCallback { playPauseFallback() }
            return
        }
        connectAppRemote(showAuth = false)
        playPauseFallback()
    }

    override fun next() {
        val active = remote?.takeIf { it.isConnected }
        if (active != null) {
            active.playerApi.skipNext().setErrorCallback { host.background.execute { api.next() } }
            return
        }
        host.background.execute { api.next() }
    }

    override fun previous() {
        val active = remote?.takeIf { it.isConnected }
        if (active != null) {
            active.playerApi.skipPrevious().setErrorCallback { host.background.execute { api.previous() } }
            return
        }
        host.background.execute { api.previous() }
    }

    override fun seekTo(ms: Long) {
        val target = ms.coerceAtLeast(0L)
        val active = remote?.takeIf { it.isConnected }
        if (active != null) {
            active.playerApi.seekTo(target).setErrorCallback { host.background.execute { api.seekTo(target) } }
            return
        }
        host.background.execute { api.seekTo(target) }
    }

    // ------------------------------------------------------------------ Internals

    private fun playQuery(query: String) {
        val localUri = resolveQuery(query)
        if (localUri != null) {
            playUri(localUri, shuffle = false)
            return
        }
        host.background.execute {
            val found = SpotifyRanker.rank(query, api.search(query, limit = 1)).firstOrNull()?.entry?.uri
            host.main.post {
                if (found != null) {
                    playUri(found, shuffle = false)
                } else {
                    launchPlaySearchIntent(query)
                }
            }
        }
    }

    private fun playViaWebOrIntent(uri: String, shuffle: Boolean) {
        host.background.execute {
            val ok = api.play(uri, shuffle)
            if (!ok) host.main.post { openSpotifyUri(uri) }
        }
    }

    private fun toggleLikeViaWeb(trackId: String, onDone: (Boolean) -> Unit) {
        host.background.execute {
            val saved = api.isTrackSaved(trackId) ?: return@execute
            val next = !saved
            val ok = if (next) api.saveTrack(trackId) else api.removeTrack(trackId)
            if (ok) {
                heard = trackId to next
                onLikeChanged(trackId, next)
                host.main.post { onDone(next) }
            }
        }
    }

    private fun playPauseFallback() {
        val playing = host.nowPlaying.isPlaying
        host.background.execute {
            val ok = if (playing) api.pause() else api.resume()
            if (!ok) host.main.post { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY) }
        }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun openSpotifyUri(uri: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            .setPackage(SPOTIFY_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            host.context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "couldn't open Spotify URI $uri", e)
        }
    }

    private fun launchPlaySearchIntent(query: String) {
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(SPOTIFY_PACKAGE)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, ANY_MEDIA_ITEM)
            .putExtra(SearchManager.QUERY, query)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            host.context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "couldn't launch Spotify play search", e)
        }
    }

    private fun connectAppRemote(showAuth: Boolean) {
        host.main.post {
            if (isAppRemoteConnected || connecting) return@post
            val id = auth.clientId
            if (id.isEmpty() || !SpotifyAppRemote.isSpotifyInstalled(host.context)) return@post
            host.main.removeCallbacks(reconnect)
            connecting = true
            val params = ConnectionParams.Builder(id)
                .setRedirectUri(auth.redirectUri)
                .showAuthView(showAuth)
                .build()
            SpotifyAppRemote.connect(
                host.context,
                params,
                object : Connector.ConnectionListener {
                    override fun onConnected(appRemote: SpotifyAppRemote) {
                        host.main.post {
                            connecting = false
                            backoffMs = INITIAL_BACKOFF_MS
                            remote = appRemote
                            subscribePlayerState(appRemote)
                            notifyListeners()
                        }
                    }

                    override fun onFailure(throwable: Throwable) {
                        host.main.post {
                            connecting = false
                            remote = null
                            remotePaused = null
                            Log.w(TAG, "App Remote connect failed: ${throwable.javaClass.simpleName}")
                            notifyListeners()
                            if (!isRefusal(throwable)) scheduleReconnect()
                        }
                    }
                },
            )
        }
    }

    private fun subscribePlayerState(appRemote: SpotifyAppRemote) {
        stateSub?.cancel()
        val sub = appRemote.playerApi.subscribeToPlayerState()
        sub.setEventCallback { state ->
            remotePaused = state.isPaused
            askLiked(appRemote, state.track?.uri)
        }
        sub.setErrorCallback {
            host.main.post {
                if (remote === appRemote) {
                    disconnectRemote()
                    scheduleReconnect()
                }
            }
        }
        stateSub = sub
    }

    /** Spotify said no, rather than dropped out: asking again changes nothing until the user plays something or connects. */
    private fun isRefusal(e: Throwable) = e is UserNotAuthorizedException || e is AuthenticationFailedException || e is NotLoggedInException

    private fun scheduleReconnect() {
        if (!warmRequested && !auth.isConnected) return
        if (auth.clientId.isEmpty() || !SpotifyAppRemote.isSpotifyInstalled(host.context)) return
        host.main.removeCallbacks(reconnect)
        host.main.postDelayed(reconnect, backoffMs)
        backoffMs = (backoffMs * 2L).coerceAtMost(MAX_BACKOFF_MS)
    }

    private fun disconnectRemote() {
        host.main.post {
            host.main.removeCallbacks(reconnect)
            connecting = false
            stateSub?.cancel()
            stateSub = null
            remotePaused = null
            remote?.let(SpotifyAppRemote::disconnect)
            remote = null
        }
    }

    private fun notifyListeners() {
        host.main.post {
            for (i in listeners.indices.reversed()) listeners[i]()
        }
    }

    companion object {
        const val SPOTIFY_PACKAGE = "com.spotify.music"
        const val SEARCH_URI_PREFIX = "spotify:search:"
        private const val TRACK_URI = "spotify:track:"

        private const val TAG = "min/spotify"
        private const val UP_NEXT = 6
        private const val ANY_MEDIA_ITEM = "vnd.android.cursor.item/*"
        private const val INITIAL_BACKOFF_MS = 2_000L
        private const val MAX_BACKOFF_MS = 30_000L
    }
}
