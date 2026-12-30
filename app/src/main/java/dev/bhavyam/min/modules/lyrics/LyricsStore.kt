package dev.bhavyam.min.modules.lyrics

import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.music.LyricsSource
import dev.bhavyam.min.music.LyricsState
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Watches [ModuleHost.nowPlaying] while anything listens, serves cached lyrics immediately, and
 * fetches missing tracks from LRCLIB on [ModuleHost.background] with stale-response cancellation.
 */
internal class LyricsStore(private val host: ModuleHost) : LyricsSource {

    private val cache = LyricsCache(File(host.context.cacheDir, CACHE_DIR))
    private val client = LrclibClient()
    private val listeners = ArrayList<() -> Unit>()
    private val generation = AtomicInteger(0)
    private val memory = object : LinkedHashMap<String, LyricsState>(MEMORY_LIMIT + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsState>): Boolean = size > MEMORY_LIMIT
    }
    private val onNowPlaying: () -> Unit = ::syncTrack

    private var watching = false
    private var currentKey: String? = null

    override var state: LyricsState = LyricsState.None
        private set

    override fun addListener(listener: () -> Unit) {
        listeners += listener
        if (!watching) {
            watching = true
            host.nowPlaying.addListener(onNowPlaying)
        }
        syncTrack()
    }

    override fun removeListener(listener: () -> Unit) {
        listeners -= listener
        if (listeners.isEmpty() && watching) {
            watching = false
            host.nowPlaying.removeListener(onNowPlaying)
            if (currentKey != null && currentKey !in memory) currentKey = null
        }
    }

    override fun indexAt(positionMs: Long): Int {
        val current = state
        return if (current is LyricsState.Synced) LrcParser.indexAt(current.lines, positionMs) else -1
    }

    private fun syncTrack() {
        val song = host.nowPlaying.song
        if (song == null || song.title.isBlank()) {
            if (currentKey != null || state !is LyricsState.None) {
                currentKey = null
                generation.incrementAndGet()
                publish(LyricsState.None)
            }
            return
        }

        val key = LyricsCache.keyOf(song.artist, song.title)
        if (key == currentKey) return
        currentKey = key
        val token = generation.incrementAndGet()

        val cached = memory[key]
        if (cached != null) {
            publish(cached)
            return
        }

        publish(LyricsState.Loading)
        val title = song.title
        val artist = song.artist
        val durationMs = song.length

        host.background.execute {
            if (generation.get() != token) return@execute
            val resolved = loadTrack(artist, title, durationMs, token) ?: return@execute
            host.main.post {
                if (generation.get() != token) return@post
                if (resolved.remember) memory[key] = resolved.state
                publish(resolved.state)
            }
        }
    }

    private class Resolved(val state: LyricsState, val remember: Boolean)

    private fun loadTrack(artist: String, title: String, durationMs: Long, token: Int): Resolved? {
        when (val disk = cache.get(artist, title)) {
            is LyricsCache.Entry.Synced -> {
                val lines = LrcParser.parse(disk.lrc)
                val next = if (lines.isNotEmpty()) LyricsState.Synced(lines) else LyricsState.None
                return Resolved(next, remember = true)
            }
            is LyricsCache.Entry.Plain -> {
                val lines = LrcParser.parsePlain(disk.text)
                val next = if (lines.isNotEmpty()) LyricsState.Plain(lines) else LyricsState.None
                return Resolved(next, remember = true)
            }
            is LyricsCache.Entry.Missing -> return Resolved(LyricsState.None, remember = true)
            null -> Unit
        }

        return when (val fetched = client.fetch(title, artist, durationMs) { generation.get() != token }) {
            is LrclibClient.FetchResult.Cancelled -> null
            is LrclibClient.FetchResult.Synced -> {
                val lines = LrcParser.parse(fetched.lrc)
                if (lines.isNotEmpty()) {
                    cache.putSynced(artist, title, fetched.lrc)
                    Resolved(LyricsState.Synced(lines), remember = true)
                } else {
                    Resolved(LyricsState.None, remember = false)
                }
            }
            is LrclibClient.FetchResult.Plain -> {
                val lines = LrcParser.parsePlain(fetched.text)
                if (lines.isNotEmpty()) {
                    cache.putPlain(artist, title, fetched.text)
                    Resolved(LyricsState.Plain(lines), remember = true)
                } else {
                    Resolved(LyricsState.None, remember = false)
                }
            }
            is LrclibClient.FetchResult.NotFound -> {
                cache.putMissing(artist, title)
                Resolved(LyricsState.None, remember = true)
            }
            is LrclibClient.FetchResult.Failed -> Resolved(LyricsState.None, remember = false)
        }
    }

    private fun publish(next: LyricsState) {
        if (state == next) return
        state = next
        for (i in listeners.indices.reversed()) listeners[i]()
    }

    private companion object {
        const val CACHE_DIR = "lyrics"
        const val MEMORY_LIMIT = 16
    }
}
