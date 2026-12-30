package dev.bhavyam.min.modules.spotify

import android.util.LruCache
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchProvider
import java.util.concurrent.Executors

/**
 * Universal search provider for Spotify (active whenever Spotify is connected, even when Music Mode
 * home is off): matches synced library items instantaneously offline via [FuzzyMatcher], and runs a
 * debounced (~250 ms) live Spotify Web API search for queries >= 2 chars with stale cancellation
 * and per-query LRU caching.
 */
internal class SpotifyProvider(
    private val host: ModuleHost,
    private val auth: SpotifyAuth,
    private val api: SpotifyApi,
    private val library: SpotifyLibrary,
    private val player: WarmPlayer,
    private val enabled: () -> Boolean,
) : SearchProvider {

    override val category = Category("spotify", "Spotify")
    override val isAvailable: Boolean get() = auth.isConnected && enabled()

    /** What Spotify answered for one query, and the items made for it, by id. */
    private class Live(val hits: List<SpotifySearchHit>, val items: Map<String, SpotifyItem>)

    private val liveExecutor = Executors.newSingleThreadExecutor()
    private val liveCache = LruCache<String, Live>(CACHE_SIZE)
    private val seenIds = HashSet<String>(32)

    @Volatile private var offlineItems: List<SpotifyItem> = emptyList()
    @Volatile private var pendingQuery = ""
    private val triggerLive = Runnable { fetchLive(pendingQuery) }

    init {
        library.addListener {
            rebuildOffline()
            host.refreshSearch()
        }
        rebuildOffline()
    }

    override fun query(query: Query, out: Hits) {
        val q = query.normalized
        val local = offlineItems
        val live = if (q.length < MIN_LIVE_QUERY || query.isWriting) null else liveCache.get(q)
        val phoneBest = out.best
        var libraryTier = 0
        seenIds.clear()

        for (i in local.indices) {
            val item = local[i]
            val score = Hits.scoreOf(query, item)
            if (score != FuzzyMatcher.NO_MATCH) {
                seenIds += item.id
                libraryTier = maxOf(libraryTier, FuzzyMatcher.tier(score))
                out.add(item, if (live == null) score else SpotifyRanker.inLibrary(q, hitOf(item.entry, live), score))
            }
        }

        if (q.length < MIN_LIVE_QUERY || query.isWriting) {
            cancelPending()
            return
        }

        if (live != null) {
            cancelPending()
            for (hit in SpotifyRanker.rank(q, live.hits, libraryTier, phoneBest)) {
                if (seenIds.add(hit.entry.uri)) live.items[hit.entry.uri]?.let { out.add(it, hit.score) }
            }
            return
        }

        if (api.isRateLimited || q == pendingQuery) return
        pendingQuery = q
        host.main.removeCallbacks(triggerLive)
        host.main.postDelayed(triggerLive, LIVE_DEBOUNCE_MS)
    }

    /** A library item as Spotify ranked it, or, when it didn't answer with it, as its best guess: it is the user's own. */
    private fun hitOf(entry: SpotifyEntry, live: Live) =
        live.hits.firstOrNull { it.entry.uri == entry.uri } ?: SpotifySearchHit(entry, rank = 0, album = entry.extraKeys.joinToString(" "))

    /** Resolves any `spotify:*` item (from synced library or remembered live search) for Home / Pins. */
    override fun find(id: String): SearchItem? {
        if (!id.startsWith(SPOTIFY_URI_PREFIX)) return null
        val local = offlineItems
        for (i in local.indices) if (local[i].id == id) return local[i]
        return library.find(id)?.let(::toItem)
    }

    fun clearCache() {
        cancelPending()
        liveCache.evictAll()
    }

    private fun cancelPending() {
        if (pendingQuery.isEmpty()) return
        pendingQuery = ""
        host.main.removeCallbacks(triggerLive)
    }

    private fun fetchLive(query: String) {
        if (query.isEmpty() || query != pendingQuery) return
        liveExecutor.execute {
            if (query != pendingQuery) return@execute
            val hits = api.search(query)
            library.remember(hits.map { it.entry })
            val built = Live(hits, hits.associate { it.entry.uri to toItem(it.entry) })
            host.main.post {
                liveCache.put(query, built)
                if (query == pendingQuery) {
                    pendingQuery = ""
                    host.refreshSearch()
                }
            }
        }
    }

    private fun rebuildOffline() {
        offlineItems = library.entries.map(::toItem)
    }

    private fun toItem(entry: SpotifyEntry) = SpotifyItem(
        entry = entry,
        player = player,
        isLiked = library::isLiked,
        onLikeUpdated = {
            rebuildOffline()
            liveCache.evictAll()
            host.refreshSearch()
        },
    )

    private companion object {
        const val SPOTIFY_URI_PREFIX = "spotify:"
        const val MIN_LIVE_QUERY = 2
        const val LIVE_DEBOUNCE_MS = 250L
        const val CACHE_SIZE = 64
    }
}
