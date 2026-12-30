package dev.bhavyam.min.modules.spotify

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/** The four Spotify item types surfaced in universal search and home shortcuts. */
internal enum class SpotifyKind(val path: String, val label: String) {
    Track("track", "Track"),
    Artist("artist", "Artist"),
    Album("album", "Album"),
    Playlist("playlist", "Playlist"),
    ;

    companion object {
        fun ofPath(path: String): SpotifyKind? = entries.firstOrNull { it.path == path }
    }
}

/**
 * One Spotify track, artist, album or playlist. Its [uri] (`spotify:<kind>:<id>`) is also its
 * stable search ID, so dragging any result onto Home keeps working across restarts.
 */
internal data class SpotifyEntry(
    val uri: String,
    val kind: SpotifyKind,
    val title: String,
    val subtitle: String,
    val imageUrl: String = "",
    val extraKeys: List<String> = emptyList(),
) {
    val spotifyId: String get() = uri.substringAfterLast(':')
    val webUrl: String get() = "https://open.spotify.com/${kind.path}/$spotifyId"

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("uri", uri)
        addProperty("kind", kind.path)
        addProperty("title", title)
        addProperty("subtitle", subtitle)
        if (imageUrl.isNotEmpty()) addProperty("image", imageUrl)
        if (extraKeys.isNotEmpty()) {
            add("keys", JsonArray().apply { extraKeys.forEach(::add) })
        }
    }

    companion object {
        fun fromJson(obj: JsonObject): SpotifyEntry? {
            val uri = obj.stringOrEmpty("uri")
            val kind = SpotifyKind.ofPath(obj.stringOrEmpty("kind")) ?: return null
            val title = obj.stringOrEmpty("title")
            if (uri.isEmpty() || title.isEmpty()) return null
            val subtitle = obj.stringOrEmpty("subtitle")
            val image = obj.stringOrEmpty("image")
            val keys = obj.getAsJsonArray("keys")?.mapNotNull { el ->
                el.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
            }.orEmpty()
            return SpotifyEntry(uri, kind, title, subtitle, image, keys)
        }

        private fun JsonObject.stringOrEmpty(key: String): String =
            get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
    }
}
