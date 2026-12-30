package dev.bhavyam.min.modules.media

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.music.PlayerBackend
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/** A music app that can play something from a search: its [name], and the [packageName] that opens it. */
internal class Player(val name: String, val packageName: String)

/**
 * "Play <something>": the first action plays it in the preferred music app, one more for each
 * other app that can. The app is asked to search for it, so a song, an artist or an album all work.
 */
internal class PlayItem(
    private val subject: String,
    players: List<Player>,
    backend: PlayerBackend? = null,
) : SearchItem {
    override val id = "answer:play"
    override val title = "Play $subject"
    override val detail = if (backend?.isConnected == true) SPOTIFY_NAME else players.firstOrNull()?.name
    override val keys = emptyArray<SearchKey>()
    override val actions: List<ItemAction> = buildList {
        if (backend != null && backend.isConnected) {
            add(
                ItemAction(SPOTIFY_DIRECT_ID, SPOTIFY_NAME, Icons.play, opens = false) { _, _ ->
                    backend.playUri("$SPOTIFY_SEARCH_PREFIX${Uri.encode(subject)}")
                },
            )
            for (player in players) {
                if (player.packageName == SPOTIFY_PACKAGE) continue
                add(ItemAction(player.packageName, player.name, Icons.play) { context, source -> Launch.start(context, source, playIntent(player), TAG) })
            }
        } else {
            for (player in players) {
                add(ItemAction(player.packageName, player.name, Icons.play) { context, source -> Launch.start(context, source, playIntent(player), TAG) })
            }
        }
    }

    private fun playIntent(player: Player) = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        .setPackage(player.packageName)
        .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, ANY_MEDIA_ITEM)
        .putExtra(SearchManager.QUERY, subject)

    companion object {
        /** What follows "play ", if it is at least two characters. [text] is the query as typed. */
        fun subjectOf(text: String): String? {
            if (!text.startsWith(PREFIX, ignoreCase = true)) return null
            return text.substring(PREFIX.length).trim().takeIf { it.length >= MIN_SUBJECT }
        }

        private const val TAG = "min/media"
        private const val PREFIX = "play "
        private const val MIN_SUBJECT = 2
        private const val SPOTIFY_NAME = "Spotify"
        private const val SPOTIFY_PACKAGE = "com.spotify.music"
        private const val SPOTIFY_DIRECT_ID = "spotify_direct"
        private const val SPOTIFY_SEARCH_PREFIX = "spotify:search:"

        /** "Not a particular kind of media": the app decides whether it is a song, an artist or an album. */
        private const val ANY_MEDIA_ITEM = "vnd.android.cursor.item/*"
    }
}
