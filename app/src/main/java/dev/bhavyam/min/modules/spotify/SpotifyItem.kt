package dev.bhavyam.min.modules.spotify

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * A Spotify track, artist, album or playlist in min's universal search (and draggable onto Home).
 * - Artists / albums / playlists: Play · Shuffle · Open in Spotify
 * - Tracks: Play · Queue · Like · Open in Spotify
 */
internal class SpotifyItem(
    val entry: SpotifyEntry,
    private val player: WarmPlayer,
    private val isLiked: (String) -> Boolean,
    private val onLikeUpdated: () -> Unit,
) : SearchItem {

    override val id: String = entry.uri
    override val title: String = entry.title
    override val detail: String = entry.subtitle
    override val thumbnail = SpotifyThumbnails.of(entry.imageUrl)
    override val share: Share = Share.text { entry.webUrl }

    override val keys: Array<SearchKey> = buildList {
        add(SearchKey(entry.title))
        for (extra in entry.extraKeys) add(SearchKey(extra))
        add(SearchKey("${entry.kind.label} ${entry.title}"))
    }.toTypedArray()

    override val actions: List<ItemAction> = when (entry.kind) {
        SpotifyKind.Track -> listOf(
            ItemAction("play", "Play", Icons.play, opens = false) { _, _ ->
                player.playUri(entry.uri, shuffle = false)
            },
            ItemAction("queue", "Queue", Icons.plus, opens = false) { _, _ ->
                player.queueUri(entry.uri)
            },
            ItemAction(
                id = "like",
                label = if (isLiked(entry.spotifyId)) "Unlike" else "Like",
                glyph = if (isLiked(entry.spotifyId)) Icons.check else Icons.bookmark,
                opens = false,
            ) { _, _ ->
                player.toggleLike(entry.spotifyId) { onLikeUpdated() }
            },
            openAction(),
        )
        SpotifyKind.Artist, SpotifyKind.Album, SpotifyKind.Playlist -> listOf(
            ItemAction("play", "Play", Icons.play, opens = false) { _, _ ->
                player.playUri(entry.uri, shuffle = false)
            },
            ItemAction("shuffle", "Shuffle", Icons.shuffle, opens = false) { _, _ ->
                player.playUri(entry.uri, shuffle = true)
            },
            openAction(),
        )
    }

    private fun openAction() = ItemAction("open", "Spotify", Icons.open, opens = true) { context, source ->
        openInSpotify(context, source)
    }

    private fun openInSpotify(context: Context, source: View?) {
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(entry.uri)).setPackage(WarmPlayer.SPOTIFY_PACKAGE)
        if (context.packageManager.resolveActivity(appIntent, 0) != null) {
            Launch.start(context, source, appIntent, TAG)
        } else {
            Launch.start(context, source, Intent(Intent.ACTION_VIEW, Uri.parse(entry.webUrl)), TAG)
        }
    }

    private companion object {
        const val TAG = "min/spotify"
    }
}
