package dev.bhavyam.min.modules.spotify

import android.os.SystemClock
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLEncoder

/**
 * Spotify Web API client: universal search, library sync, playback control, and track saving.
 * Handles 2026 Dev Mode constraints gracefully (small page limits, 403 no-crash, 429 Retry-After
 * backoff, single 401 refresh retry). Always called off the main thread.
 */
internal class SpotifyApi(private val auth: SpotifyAuth) {

    @Volatile private var rateLimitedUntilMs = 0L

    val isRateLimited: Boolean get() = SystemClock.elapsedRealtime() < rateLimitedUntilMs

    // ------------------------------------------------------------------ Search

    /** Live search across tracks, artists, albums and playlists with Spotify's per-type relevance rank. */
    fun search(query: String, limit: Int = SEARCH_LIMIT): List<SpotifySearchHit> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val url = "$BASE/search?q=${encode(trimmed)}&type=track,artist,album,playlist&limit=${limit.coerceIn(1, MAX_SEARCH_LIMIT)}"
        val root = getJson(url) ?: return emptyList()
        val out = ArrayList<SpotifySearchHit>()
        root.obj("tracks")?.arr("items")?.collect(out, ::parseTrack)
        root.obj("artists")?.arr("items")?.collect(out, ::parseArtist)
        root.obj("albums")?.arr("items")?.collect(out, ::parseAlbum)
        root.obj("playlists")?.arr("items")?.collect(out, ::parsePlaylist)
        return out
    }

    // ------------------------------------------------------------------ Library

    fun playlists(maxItems: Int = MAX_PLAYLISTS): List<SpotifyEntry> =
        paginate("$BASE/me/playlists?limit=$PAGE_LIMIT", maxItems) { parsePlaylist(it) }

    fun savedTracks(maxItems: Int = MAX_SAVED_TRACKS): List<SpotifyEntry> =
        paginate("$BASE/me/tracks?limit=$PAGE_LIMIT", maxItems) { wrapper ->
            wrapper.obj("track")?.let(::parseTrack)
        }

    fun savedAlbums(maxItems: Int = MAX_SAVED_ALBUMS): List<SpotifyEntry> =
        paginate("$BASE/me/albums?limit=$PAGE_LIMIT", maxItems) { wrapper ->
            wrapper.obj("album")?.let(::parseAlbum)
        }

    fun followedArtists(maxItems: Int = MAX_FOLLOWED_ARTISTS): List<SpotifyEntry> {
        val out = ArrayList<SpotifyEntry>()
        var nextUrl: String? = "$BASE/me/following?type=artist&limit=$PAGE_LIMIT"
        var pages = 0
        while (nextUrl != null && out.size < maxItems && pages < MAX_PAGES) {
            val artists = getJson(nextUrl)?.obj("artists") ?: break
            artists.arr("items")?.forEachObj { parseArtist(it)?.let(out::add) }
            nextUrl = artists.str("next").ifEmpty { null }
            pages++
        }
        return out
    }

    fun recentlyPlayed(limit: Int = PAGE_LIMIT): List<SpotifyEntry> {
        val root = getJson("$BASE/me/player/recently-played?limit=${limit.coerceIn(1, PAGE_LIMIT)}") ?: return emptyList()
        val out = ArrayList<SpotifyEntry>()
        root.arr("items")?.forEachObj { item -> item.obj("track")?.let(::parseTrack)?.let(out::add) }
        return out
    }

    // ------------------------------------------------------------------ Playback

    fun play(uri: String, shuffle: Boolean = false): Boolean {
        if (shuffle) call("PUT", "$BASE/me/player/shuffle?state=true")
        val payload = JsonObject().apply {
            if (uri.startsWith("spotify:track:")) {
                add("uris", JsonArray().apply { add(uri) })
            } else {
                addProperty("context_uri", uri)
            }
        }.toString()
        val first = call("PUT", "$BASE/me/player/play", payload) ?: return false
        if (first.isOk) return true
        if (first.code == 404) {
            val deviceId = pickDeviceId() ?: return false
            return call("PUT", "$BASE/me/player/play?device_id=${encode(deviceId)}", payload)?.isOk == true
        }
        return false
    }

    fun resume(): Boolean {
        val first = call("PUT", "$BASE/me/player/play") ?: return false
        if (first.isOk) return true
        if (first.code == 404) {
            val deviceId = pickDeviceId() ?: return false
            return call("PUT", "$BASE/me/player/play?device_id=${encode(deviceId)}")?.isOk == true
        }
        return false
    }

    fun pause(): Boolean = call("PUT", "$BASE/me/player/pause")?.isOk == true

    fun next(): Boolean = call("POST", "$BASE/me/player/next")?.isOk == true

    fun previous(): Boolean = call("POST", "$BASE/me/player/previous")?.isOk == true

    fun seekTo(ms: Long): Boolean = call("PUT", "$BASE/me/player/seek?position_ms=${ms.coerceAtLeast(0L)}")?.isOk == true

    fun queue(uri: String): Boolean {
        val first = call("POST", "$BASE/me/player/queue?uri=${encode(uri)}") ?: return false
        if (first.isOk) return true
        if (first.code == 404) {
            val deviceId = pickDeviceId() ?: return false
            return call("POST", "$BASE/me/player/queue?uri=${encode(uri)}&device_id=${encode(deviceId)}")?.isOk == true
        }
        return false
    }

    /** The songs coming up, [most] at most. */
    fun upNext(most: Int): List<SpotifyEntry> {
        val out = ArrayList<SpotifyEntry>()
        getJson("$BASE/me/player/queue")?.arr("queue")?.forEachObj { parseTrack(it)?.let(out::add) }
        return out.take(most)
    }

    // ------------------------------------------------------------------ Library mutations

    fun isTrackSaved(trackId: String): Boolean? {
        // The older address is gone for apps made since February 2026.
        val old = call("GET", "$BASE/me/tracks/contains?ids=${encode(trackId)}") ?: return null
        val resp = if (old.code != 403 && old.code != 404) old
        else call("GET", "$BASE/me/library/contains?uris=${encode("spotify:track:$trackId")}") ?: return null
        if (!resp.isOk) return null
        return try {
            val arr = JsonParser.parseString(resp.body).takeIf { it.isJsonArray }?.asJsonArray ?: return null
            arr.firstOrNull()?.takeIf { it.isJsonPrimitive }?.asBoolean
        } catch (_: RuntimeException) {
            null
        }
    }

    fun saveTrack(trackId: String): Boolean {
        val resp = call("PUT", "$BASE/me/tracks?ids=${encode(trackId)}")
        if (resp?.isOk == true) return true
        if (resp != null && (resp.code == 403 || resp.code == 404)) {
            return call("PUT", "$BASE/me/library?uris=${encode("spotify:track:$trackId")}")?.isOk == true
        }
        return false
    }

    fun removeTrack(trackId: String): Boolean {
        val resp = call("DELETE", "$BASE/me/tracks?ids=${encode(trackId)}")
        if (resp?.isOk == true) return true
        if (resp != null && (resp.code == 403 || resp.code == 404)) {
            return call("DELETE", "$BASE/me/library?uris=${encode("spotify:track:$trackId")}")?.isOk == true
        }
        return false
    }

    // ------------------------------------------------------------------ Internals

    private fun pickDeviceId(): String? {
        val devices = getJson("$BASE/me/player/devices")?.arr("devices") ?: return null
        var fallback: String? = null
        var phone: String? = null
        devices.forEachObj { d ->
            val id = d.str("id")
            if (id.isEmpty()) return@forEachObj
            if (d.bool("is_active")) return id
            if (phone == null && d.str("type").equals("Smartphone", ignoreCase = true)) phone = id
            if (fallback == null) fallback = id
        }
        return phone ?: fallback
    }

    private fun paginate(startUrl: String, maxItems: Int, parse: (JsonObject) -> SpotifyEntry?): List<SpotifyEntry> {
        val out = ArrayList<SpotifyEntry>()
        var nextUrl: String? = startUrl
        var pages = 0
        while (nextUrl != null && out.size < maxItems && pages < MAX_PAGES) {
            val root = getJson(nextUrl) ?: break
            root.arr("items")?.forEachObj { parse(it)?.let(out::add) }
            nextUrl = root.str("next").ifEmpty { null }
            pages++
        }
        return out
    }

    private fun getJson(url: String): JsonObject? {
        val resp = call("GET", url) ?: return null
        if (!resp.isOk || resp.body.isEmpty()) return null
        return try {
            JsonParser.parseString(resp.body).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun call(method: String, url: String, body: String? = null): SpotifyNet.Response? {
        if (isRateLimited) return null
        var token = auth.validAccessToken() ?: return null
        var resp = SpotifyNet.request(method, url, mapOf("Authorization" to "Bearer $token"), body) ?: return null
        if (resp.code == 401) {
            token = auth.validAccessToken(forceRefresh = true) ?: return resp
            resp = SpotifyNet.request(method, url, mapOf("Authorization" to "Bearer $token"), body) ?: return null
        }
        if (resp.code == 429) {
            val waitSec = resp.retryAfterSec.coerceIn(MIN_RETRY_SEC, MAX_RETRY_SEC)
            rateLimitedUntilMs = SystemClock.elapsedRealtime() + waitSec * 1000L
            Log.w(TAG, "Spotify rate limited; backing off ${waitSec}s")
        } else if (resp.code == 403) {
            Log.w(TAG, "Spotify 403 for $method ${url.substringBefore('?')}")
        }
        return resp
    }

    private fun parseTrack(obj: JsonObject): SpotifyEntry? {
        val uri = obj.str("uri")
        val name = obj.str("name")
        if (uri.isEmpty() || name.isEmpty()) return null
        val artists = obj.arr("artists")?.mapNotNull { el ->
            el.takeIf { it.isJsonObject }?.asJsonObject?.str("name")?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        val artistText = artists.joinToString(", ")
        val album = obj.obj("album")
        val albumName = album?.str("name").orEmpty()
        val image = bestImage(album?.arr("images"))
        val keys = ArrayList<String>(3)
        if (artistText.isNotEmpty()) {
            keys += "$artistText $name"
            keys += "$name $artistText"
        }
        if (albumName.isNotEmpty() && !albumName.equals(name, ignoreCase = true)) keys += albumName
        return SpotifyEntry(uri, SpotifyKind.Track, name, artistText.ifEmpty { SpotifyKind.Track.label }, image, keys)
    }

    private fun parseArtist(obj: JsonObject): SpotifyEntry? {
        val uri = obj.str("uri")
        val name = obj.str("name")
        if (uri.isEmpty() || name.isEmpty()) return null
        val image = bestImage(obj.arr("images"))
        return SpotifyEntry(uri, SpotifyKind.Artist, name, SpotifyKind.Artist.label, image)
    }

    private fun parseAlbum(obj: JsonObject): SpotifyEntry? {
        val uri = obj.str("uri")
        val name = obj.str("name")
        if (uri.isEmpty() || name.isEmpty()) return null
        val artists = obj.arr("artists")?.mapNotNull { el ->
            el.takeIf { it.isJsonObject }?.asJsonObject?.str("name")?.takeIf { it.isNotEmpty() }
        }.orEmpty().joinToString(", ")
        val image = bestImage(obj.arr("images"))
        val keys = if (artists.isNotEmpty()) listOf("$artists $name", "$name $artists") else emptyList()
        return SpotifyEntry(uri, SpotifyKind.Album, name, artists.ifEmpty { SpotifyKind.Album.label }, image, keys)
    }

    private fun parsePlaylist(obj: JsonObject): SpotifyEntry? {
        val uri = obj.str("uri")
        val name = obj.str("name")
        if (uri.isEmpty() || name.isEmpty()) return null
        val owner = obj.obj("owner")?.str("display_name").orEmpty()
        val subtitle = if (owner.isNotEmpty()) "Playlist · $owner" else SpotifyKind.Playlist.label
        val image = bestImage(obj.arr("images"))
        return SpotifyEntry(uri, SpotifyKind.Playlist, name, subtitle, image)
    }

    /** Prefers a medium (~300px) cover image so thumbnails stay crisp without downloading 640px+ art. */
    private fun bestImage(images: JsonArray?): String {
        if (images == null || images.size() == 0) return ""
        var best = ""
        var bestDiff = Int.MAX_VALUE
        images.forEachObj { img ->
            val url = img.str("url")
            if (url.isEmpty()) return@forEachObj
            val w = img.int("width")
            if (w <= 0) {
                if (best.isEmpty()) best = url
                return@forEachObj
            }
            val diff = kotlin.math.abs(w - TARGET_IMAGE_PX)
            if (diff < bestDiff) {
                bestDiff = diff
                best = url
            }
        }
        return best
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun JsonObject.obj(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.arr(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.str(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

    private fun JsonObject.int(key: String): Int = try {
        get(key)?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
    } catch (_: RuntimeException) {
        0
    }

    private fun JsonObject.optionalInt(key: String): Int = try {
        get(key)?.takeIf { it.isJsonPrimitive }?.asInt ?: SpotifySearchHit.UNKNOWN_POPULARITY
    } catch (_: RuntimeException) {
        SpotifySearchHit.UNKNOWN_POPULARITY
    }

    private fun JsonObject.bool(key: String): Boolean = try {
        get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
    } catch (_: RuntimeException) {
        false
    }

    private inline fun JsonArray.collect(out: MutableList<SpotifySearchHit>, parse: (JsonObject) -> SpotifyEntry?) {
        var rank = 0
        forEachObj { obj ->
            val entry = parse(obj) ?: return@forEachObj
            val album = if (entry.kind == SpotifyKind.Track) obj.obj("album")?.str("name").orEmpty() else ""
            out += SpotifySearchHit(entry, rank++, obj.optionalInt("popularity"), album)
        }
    }

    private inline fun JsonArray.forEachObj(block: (JsonObject) -> Unit) {
        for (i in 0 until size()) {
            val el: JsonElement = get(i)
            if (el.isJsonObject) block(el.asJsonObject)
        }
    }

    companion object {
        private const val TAG = "min/spotify"
        private const val BASE = "https://api.spotify.com/v1"
        private const val SEARCH_LIMIT = 5
        private const val MAX_SEARCH_LIMIT = 10
        private const val PAGE_LIMIT = 20
        private const val MAX_PAGES = 5
        private const val MAX_PLAYLISTS = 100
        private const val MAX_SAVED_TRACKS = 100
        private const val MAX_SAVED_ALBUMS = 60
        private const val MAX_FOLLOWED_ARTISTS = 80
        private const val TARGET_IMAGE_PX = 300
        private const val MIN_RETRY_SEC = 2
        private const val MAX_RETRY_SEC = 60
    }
}
