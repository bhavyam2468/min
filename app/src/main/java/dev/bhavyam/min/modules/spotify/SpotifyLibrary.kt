package dev.bhavyam.min.modules.spotify

import android.os.SystemClock
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.SearchKey
import java.io.File
import java.io.IOException

/**
 * Synced Spotify library (playlists, liked songs, saved albums, followed artists, recently played)
 * plus a bounded disk cache of seen live search results so any Spotify item dragged onto Home stays
 * resolvable offline and across restarts.
 */
internal class SpotifyLibrary(
    private val host: ModuleHost,
    private val auth: SpotifyAuth,
    private val api: SpotifyApi,
) {
    private val cacheFile = File(host.context.noBackupFilesDir, CACHE_FILE)
    private val lock = Any()
    private val listeners = ArrayList<() -> Unit>()

    @Volatile var entries: List<SpotifyEntry> = emptyList()
        private set

    private var byUri = LinkedHashMap<String, SpotifyEntry>()
    private var remembered = LinkedHashMap<String, SpotifyEntry>()
    private var likedTrackIds = HashSet<String>()

    @Volatile private var syncing = false
    @Volatile private var lastSyncMs = 0L

    init {
        host.background.execute { loadFromDisk() }
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    fun find(uri: String): SpotifyEntry? = synchronized(lock) {
        byUri[uri] ?: remembered[uri]
    }

    fun isLiked(trackId: String): Boolean = synchronized(lock) {
        trackId in likedTrackIds
    }

    fun setLiked(trackId: String, liked: Boolean) {
        synchronized(lock) {
            if (liked) likedTrackIds += trackId else likedTrackIds -= trackId
        }
        host.background.execute { saveToDisk() }
        notifyListeners()
    }

    /** Remembers live search entries so dragging any of them onto Home resolves cleanly across restarts. */
    fun remember(items: List<SpotifyEntry>) {
        if (items.isEmpty()) return
        var changed = false
        synchronized(lock) {
            for (item in items) {
                if (item.uri !in byUri) {
                    val prev = remembered.remove(item.uri)
                    remembered[item.uri] = item
                    if (prev != item) changed = true
                }
            }
            while (remembered.size > MAX_REMEMBERED) {
                val oldest = remembered.keys.firstOrNull() ?: break
                remembered.remove(oldest)
            }
        }
        if (changed) host.background.execute { saveToDisk() }
    }

    /** Instant offline best match for `"play <query>"`, or null if no strong library match exists. */
    fun bestMatchUri(queryText: String): String? {
        val norm = FuzzyMatcher.normalize(queryText)
        if (norm.isEmpty()) return null
        val snapshot = entries
        var bestUri: String? = null
        var bestScore = FuzzyMatcher.NO_MATCH
        for (i in snapshot.indices) {
            val e = snapshot[i]
            val score = FuzzyMatcher.score(norm, SearchKey(e.title))
            if (score > bestScore && FuzzyMatcher.tier(score) >= MIN_PLAY_TIER) {
                bestScore = score
                bestUri = e.uri
            }
        }
        return bestUri
    }

    fun sync(force: Boolean = false) {
        if (!auth.isConnected || syncing) return
        val now = SystemClock.elapsedRealtime()
        if (!force && lastSyncMs > 0L && now - lastSyncMs < SYNC_COOLDOWN_MS) return
        syncing = true
        host.background.execute {
            try {
                val playlists = api.playlists()
                val artists = api.followedArtists()
                val albums = api.savedAlbums()
                val tracks = api.savedTracks()
                val recent = api.recentlyPlayed()

                val merged = LinkedHashMap<String, SpotifyEntry>()
                for (e in playlists) merged.putIfAbsent(e.uri, e)
                for (e in artists) merged.putIfAbsent(e.uri, e)
                for (e in albums) merged.putIfAbsent(e.uri, e)
                for (e in tracks) merged.putIfAbsent(e.uri, e)
                for (e in recent) merged.putIfAbsent(e.uri, e)

                if (merged.isEmpty() && entries.isNotEmpty()) return@execute
                val liked = HashSet<String>(tracks.size)
                for (t in tracks) liked += t.spotifyId

                synchronized(lock) {
                    byUri = merged
                    likedTrackIds = liked
                    entries = ArrayList(merged.values)
                }
                lastSyncMs = SystemClock.elapsedRealtime()
                saveToDisk()
                notifyListeners()
            } finally {
                syncing = false
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            byUri.clear()
            remembered.clear()
            likedTrackIds.clear()
            entries = emptyList()
        }
        lastSyncMs = 0L
        host.background.execute { cacheFile.delete() }
        notifyListeners()
    }

    private fun loadFromDisk() {
        if (!cacheFile.exists()) return
        val root = try {
            JsonParser.parseString(cacheFile.readText(Charsets.UTF_8)).takeIf { it.isJsonObject }?.asJsonObject
        } catch (e: Exception) {
            Log.w(TAG, "couldn't read Spotify cache", e)
            null
        } ?: return

        val loaded = LinkedHashMap<String, SpotifyEntry>()
        root.getAsJsonArray("library")?.forEach { el ->
            if (el.isJsonObject) SpotifyEntry.fromJson(el.asJsonObject)?.let { loaded[it.uri] = it }
        }
        val seen = LinkedHashMap<String, SpotifyEntry>()
        root.getAsJsonArray("remembered")?.forEach { el ->
            if (el.isJsonObject) SpotifyEntry.fromJson(el.asJsonObject)?.let { seen[it.uri] = it }
        }
        val liked = HashSet<String>()
        root.getAsJsonArray("liked")?.forEach { el ->
            if (el.isJsonPrimitive) liked += el.asString
        }

        synchronized(lock) {
            if (byUri.isEmpty()) {
                byUri = loaded
                entries = ArrayList(loaded.values)
            }
            if (remembered.isEmpty()) remembered = seen
            if (likedTrackIds.isEmpty()) likedTrackIds = liked
        }
        notifyListeners()
    }

    private fun saveToDisk() {
        val root = JsonObject()
        synchronized(lock) {
            root.add("library", JsonArray().apply { byUri.values.forEach { add(it.toJson()) } })
            root.add("remembered", JsonArray().apply { remembered.values.forEach { add(it.toJson()) } })
            root.add("liked", JsonArray().apply { likedTrackIds.forEach(::add) })
        }
        try {
            val tmp = File(cacheFile.parentFile, "$CACHE_FILE.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) tmp.delete()
        } catch (e: IOException) {
            Log.w(TAG, "couldn't write Spotify cache", e)
        }
    }

    private fun notifyListeners() {
        host.main.post {
            for (i in listeners.indices.reversed()) listeners[i]()
        }
    }

    private companion object {
        const val TAG = "min/spotify"
        const val CACHE_FILE = "spotify_library.json"
        const val MAX_REMEMBERED = 200
        const val SYNC_COOLDOWN_MS = 10 * 60 * 1000L
        const val MIN_PLAY_TIER = 4
    }
}
