package dev.bhavyam.min.music

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.View
import dev.bhavyam.min.core.Launch
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor

/**
 * What is playing across the phone's media sessions, and its controls. Watches only while something
 * listens ([addListener]), and keeps the last song after its player is gone. Transport controls
 * prefer an active [PlayerBackend] when connected, fall back to Android [MediaController], and
 * wake playback with a media key event when no session is active. Listeners hear on the main thread.
 */
class NowPlaying(
    private val context: Context,
    private val background: Executor,
    private val main: Handler,
) {

    /** What UI shows of a song, and the app (its [player] package) that plays it. */
    class Song(
        val title: String,
        val artist: String,
        val app: String,
        val art: Bitmap?,
        val length: Long,
        val player: String,
        val mediaId: String = "",
        val album: String = "",
    ) {
        /** Its id on Spotify; empty when it isn't a Spotify track. */
        val trackId: String
            get() = when {
                mediaId.startsWith(TRACK_URI) -> mediaId.removePrefix(TRACK_URI).substringBefore('?')
                TRACK_URL in mediaId -> mediaId.substringAfter(TRACK_URL).substringBefore('?').substringBefore('/')
                else -> ""
            }
        val trackUri: String get() = trackId.let { if (it.isEmpty()) "" else TRACK_URI + it }
    }

    /** False while the user hasn't given min notification access. */
    var isAllowed = true
        private set
    var song: Song? = null
        private set
    var isPlaying = false
        private set

    /** Whether the song playing now is one the user went back to. */
    var wentBack = false
        private set
    private var backAt = 0L

    /** Whether a player (media session or connected [PlayerBackend]) is ready to be controlled. */
    val hasPlayer get() = current != null || backend?.isConnected == true

    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var listenerComponent: ComponentName? = null
    private var backend: PlayerBackend? = null
    private var artGen = 0
    private val onBackendChanged: () -> Unit = ::tell

    private val listeners = ArrayList<() -> Unit>()
    private var watching = false
    private var players: List<MediaController> = emptyList()
    private var current: MediaController? = null
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
    private val changed = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = choose()
        override fun onMetadataChanged(metadata: MediaMetadata?) = choose()
        override fun onSessionDestroyed() = choose()
    }

    /** Where in the song it is now (ms), carried on from when the player last said. */
    val position: Long
        get() {
            val state = current?.playbackState ?: return 0L
            val since = if (isPlaying) ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0L
            return (state.position + since).coerceIn(0L, maxOf(song?.length ?: 0L, 0L))
        }

    /** Registered by the notifications module so core never imports a module class. */
    fun setNotificationListener(component: ComponentName) {
        listenerComponent = component
        watch()
    }

    /** Attaches a direct playback backend (e.g., Spotify App Remote). */
    internal fun setBackend(next: PlayerBackend?) {
        if (backend === next) return
        backend?.removeListener(onBackendChanged)
        backend = next
        backend?.addListener(onBackendChanged)
        tell()
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
        watch()
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
        if (listeners.isNotEmpty() || !watching) return
        manager.removeOnActiveSessionsChangedListener(sessionsChanged)
        for (p in players) p.unregisterCallback(changed)
        players = emptyList()
        watching = false
    }

    /** Starts watching, or tries again: the user may have given notification access since. */
    fun watch() {
        if (watching || listeners.isEmpty()) return
        val component = listenerComponent ?: return
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, component, main)
            isAllowed = true
            watching = true
            follow(manager.getActiveSessions(component))
        } catch (_: SecurityException) { // no notification access (yet)
            isAllowed = false
            tell()
        }
    }

    /** Spotify's direct backend, only while Spotify is what is playing: other players are always driven through their own media session. */
    private fun spotifyBackend(): PlayerBackend? =
        backend?.takeIf { it.isConnected && song?.player == SPOTIFY_PACKAGE }

    fun playPause() {
        spotifyBackend()?.let {
            it.playPause()
            return
        }
        val c = current
        if (c != null) {
            c.transportControls.let { if (isPlaying) it.pause() else it.play() }
            return
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
    }

    fun next() {
        backAt = 0L
        spotifyBackend()?.let {
            it.next()
            return
        }
        val c = current
        if (c != null) c.transportControls.skipToNext() else dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun previous() {
        backAt = SystemClock.elapsedRealtime()
        spotifyBackend()?.let {
            it.previous()
            return
        }
        val c = current
        if (c != null) c.transportControls.skipToPrevious() else dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    fun seekTo(ms: Long) {
        spotifyBackend()?.let {
            it.seekTo(ms)
            return
        }
        current?.transportControls?.seekTo(ms)
    }

    // ---------------------------------------------------------------- liking it, and what is next

    /** The player's own button for liking the song, if it has one, and what pressing it does now. */
    private fun likeButton(): Pair<PlaybackState.CustomAction, LikeAction.Kind>? {
        for (button in current?.playbackState?.customActions.orEmpty()) {
            val kind = LikeAction.kindOf(button.action, button.name?.toString().orEmpty())
            if (kind != LikeAction.Kind.Other) return button to kind
        }
        return null
    }

    /** Spotify's backend, if it can like this very song. */
    private fun likingBackend() = spotifyBackend()?.takeIf { song?.trackId?.isNotEmpty() == true }

    val canLike: Boolean get() = likingBackend() != null || likeButton() != null

    val isLiked: Boolean
        get() = likingBackend()?.isLiked(song?.trackId.orEmpty()) ?: (likeButton()?.second == LikeAction.Kind.Unlike)

    /** Likes the song, or takes the like back. */
    fun toggleLike() {
        likingBackend()?.let {
            it.toggleLike(song?.trackId.orEmpty()) { tell() }
            return
        }
        likeButton()?.let { (button, _) -> current?.transportControls?.sendCustomAction(button, button.extras) }
    }

    /** The queue as the player itself publishes it, from the next song on. */
    private fun published(): List<UpNext> {
        val player = current ?: return emptyList()
        val queue = player.queue.orEmpty()
        val at = player.playbackState?.activeQueueItemId ?: MediaSession.QueueItem.UNKNOWN_ID.toLong()
        return queue.slice(UpNext.range(queue.map { it.queueId }, at, UP_NEXT)).map { item ->
            UpNext(item.description.title?.toString().orEmpty(), item.description.subtitle?.toString().orEmpty()) {
                player.transportControls.skipToQueueItem(item.queueId)
            }
        }.filter { it.title.isNotEmpty() }
    }

    val canQueue: Boolean get() = published().isNotEmpty() || spotifyBackend() != null

    /** The songs coming up, handed to [onFound] on the main thread. */
    fun upNext(onFound: (List<UpNext>) -> Unit) {
        val known = published()
        val spotify = spotifyBackend()
        if (known.isNotEmpty() || spotify == null) onFound(known) else spotify.upNext(onFound)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    /** The player's own screen of what is playing; without one, or with nobody playing now, the app that played last. Opens out of [source]. */
    fun open(source: View) {
        if (current?.sessionActivity?.let(::show) == true) return
        val app = song?.player?.let(context.packageManager::getLaunchIntentForPackage) ?: return
        Launch.start(source.context, source, app, TAG)
    }

    /** False when the player took its [screen] back. */
    private fun show(screen: PendingIntent): Boolean {
        // From Android 14 the app that sends someone else's intent has to say it may open a screen, or nothing happens.
        val options = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) null else {
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
        }
        return try {
            screen.send(context, 0, null, null, null, null, options)
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "the player's screen is gone", e)
            false
        }
    }

    private fun follow(found: List<MediaController>) {
        for (p in players) p.unregisterCallback(changed)
        players = found
        for (p in found) p.registerCallback(changed, main)
        choose()
    }

    /** The player that is playing; else the one shown last, if it is still there; else the latest. */
    private fun choose() {
        val last = current?.sessionToken
        val player = players.firstOrNull(::plays) ?: players.firstOrNull { it.sessionToken == last } ?: players.firstOrNull()
        current = player
        isPlaying = player != null && plays(player)
        player?.metadata?.let { read(player, it) }
        tell()
    }

    private fun plays(player: MediaController) = when (player.playbackState?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
        else -> false
    }

    private fun read(player: MediaController, data: MediaMetadata) {
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { data.getString(it)?.takeIf(String::isNotBlank) }.orEmpty()
        val title = text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (title.isEmpty()) return
        val artist = text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val app = labelOf(player.packageName)
        val length = data.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val mediaId = text(MediaMetadata.METADATA_KEY_MEDIA_ID, MediaMetadata.METADATA_KEY_MEDIA_URI)
        val album = text(MediaMetadata.METADATA_KEY_ALBUM)
        val art = data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: data.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val same = song?.title == title && song?.artist == artist
        if (!same) {
            artGen++
            // Going back often only starts the song over: a change long after isn't its doing.
            wentBack = SystemClock.elapsedRealtime() - backAt < BACK_MS
            backAt = 0L
        }
        val gen = artGen
        song = Song(title, artist, app, art ?: song?.art.takeIf { same }, length, player.packageName, mediaId, album)
        if (art != null || (same && song?.art != null)) return
        val uri = text(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        when {
            uri.startsWith(CONTENT) -> loadContentArt(title, artist, gen, Uri.parse(uri))
            uri.startsWith(HTTP) || uri.startsWith(HTTPS) -> loadRemoteArt(title, artist, gen, uri)
        }
    }

    private fun labelOf(packageName: String): String = try {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(packageName, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        ""
    }

    /** Some players only say where the cover is: it follows once it has been read. */
    private fun loadContentArt(title: String, artist: String, gen: Int, uri: Uri) = background.execute {
        val made = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        } catch (e: IOException) {
            Log.w(TAG, "no cover at $uri", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "not allowed to read the cover", e)
            null
        } ?: return@execute
        deliverArt(title, artist, gen, made)
    }

    /** Some streaming players expose cover art as an HTTPS URL when no inline bitmap is attached. */
    private fun loadRemoteArt(title: String, artist: String, gen: Int, url: String) = background.execute {
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return@execute
        }
        val made = try {
            connection.connectTimeout = ART_TIMEOUT_MS
            connection.readTimeout = ART_TIMEOUT_MS
            if (connection.responseCode in 200..299) connection.inputStream.use(BitmapFactory::decodeStream) else null
        } catch (e: IOException) {
            Log.w(TAG, "couldn't fetch cover at $url", e)
            null
        } finally {
            connection.disconnect()
        } ?: return@execute
        deliverArt(title, artist, gen, made)
    }

    private fun deliverArt(title: String, artist: String, gen: Int, made: Bitmap) {
        main.post {
            if (gen != artGen) return@post
            val now = song?.takeIf { it.title == title && it.artist == artist } ?: return@post
            song = Song(now.title, now.artist, now.app, made, now.length, now.player, now.mediaId, now.album)
            tell()
        }
    }

    private fun tell() {
        for (i in listeners.indices.reversed()) listeners[i]()
    }

    private companion object {
        const val TAG = "min/music"
        const val SPOTIFY_PACKAGE = "com.spotify.music"
        const val TRACK_URI = "spotify:track:"
        const val TRACK_URL = "open.spotify.com/track/"

        /** The most songs told of as coming up. */
        const val UP_NEXT = 6
        const val CONTENT = "content://"
        const val HTTP = "http://"
        const val HTTPS = "https://"
        /** How soon after going back a new song counts as the one before. */
        const val BACK_MS = 3000L
        const val ART_TIMEOUT_MS = 5000
    }
}
