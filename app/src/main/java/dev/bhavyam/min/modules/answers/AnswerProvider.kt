package dev.bhavyam.min.modules.answers

import android.os.SystemClock
import android.util.LruCache
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchProvider
import java.util.concurrent.Executor

/** What a lookup may do while it runs: show what it has so far, and learn that the query moved on. */
internal interface Live {
    /** True once nobody is waiting for the answer (the query changed): stop working. */
    val isStale: Boolean

    /** Shows [answer] as it is so far, at most every [FetchedProvider.PARTIAL_INTERVAL_MS]. */
    fun show(answer: Answer)
}

/** One way to get an answer for a query: null when it has none. */
internal fun interface Lookup {
    fun run(text: String, live: Live): Answer?
}

/**
 * Answers that arrive later, found for the query on [network]: asked once the user has paused for
 * [pause] ms on a query the phone matched only as well as [wanted] allows (given the best local
 * score), remembered per query, and dropped if the query moved on before they came back. The query
 * only leaves the phone for those, and never while it is still being typed. A query that asks for it in words ("define mango") is answered
 * whatever matched, too.
 */
internal class FetchedProvider(
    private val host: ModuleHost,
    private val network: Executor,
    override val category: Category,
    private val pause: Long,
    private val available: () -> Boolean,
    private val wanted: (Int) -> Boolean,
    /** Whether the query asks this source by name ([Phrases]): then it is answered whatever matched. */
    private val addressed: (String) -> Boolean = { false },
    private val lookup: Lookup,
) : SearchProvider {

    private val known = LruCache<String, Answer>(CACHE)
    private val missing = LruCache<String, Boolean>(CACHE)

    /** The query being waited for, read by lookups on other threads to see whether it moved on. */
    @Volatile private var asked = ""
    private val fetchLater = Runnable { fetchInBackground(asked) }

    override val isAvailable get() = available()

    override fun query(query: Query, out: Hits) {
        val text = query.text
        if (!addressed(text) && (text.length < MIN_QUERY || !wanted(out.best))) {
            host.main.removeCallbacks(fetchLater)
            asked = ""
            return
        }
        known.get(text)?.let {
            out.add(it, Hits.ANSWER)
            return
        }
        if (missing.get(text) != null || text == asked) return
        asked = text
        host.main.removeCallbacks(fetchLater)
        host.main.postDelayed(fetchLater, pause)
    }

    /** Drops what was found, when something that decides which answers may be shown has changed. */
    fun forget() {
        known.evictAll()
        missing.evictAll()
    }

    private fun fetchInBackground(text: String) {
        network.execute {
            val answer = lookup.run(text, Progress(text))
            host.main.post {
                when {
                    answer != null -> known.put(text, answer)
                    text == asked -> {
                        known.remove(text)
                        missing.put(text, true)
                    }
                    else -> known.remove(text)
                }
                if (text == asked) host.refreshSearch()
            }
        }
    }

    private inner class Progress(private val text: String) : Live {
        private var shownAt = 0L

        override val isStale get() = text != asked

        override fun show(answer: Answer) {
            val now = SystemClock.uptimeMillis()
            if (now - shownAt < PARTIAL_INTERVAL_MS) return
            shownAt = now
            host.main.post {
                if (text == asked) {
                    known.put(text, answer)
                    host.refreshSearch()
                }
            }
        }
    }

    companion object {
        /** Streamed words arrive faster than search needs to redraw. */
        const val PARTIAL_INTERVAL_MS = 80L

        private const val MIN_QUERY = 3
        private const val CACHE = 64
    }
}
