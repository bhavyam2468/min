package dev.bhavyam.min.search

import kotlin.math.pow

/**
 * What the user picks, remembered so search learns. Three memories, all decaying by half every
 * [HALF_LIFE_DAYS] days (so habits change as fast as people do):
 *  - per item: how often and how lately it was used (frecency);
 *  - per typed query: which item was chosen for it, and for its shorter prefixes at half the credit
 *    — typing "ca" and picking Calendar teaches "ca" and "c" (Alfred and Raycast work this way);
 *  - per item: which of its actions is used most (WhatsApp for one friend, a call for another).
 *
 * Reads are cheap map lookups; every change is handed to [store] to keep.
 */
class Usage(private val store: Store, private val clock: () -> Long = System::currentTimeMillis) {

    /** Where the memories live between runs. */
    interface Store {
        fun load(into: Usage)
        fun save(from: Usage)
    }

    /** A count that halves every [HALF_LIFE_DAYS]; stored as its value at [stamp]. */
    class Decaying(var value: Float, var stamp: Long) {
        fun at(now: Long): Float = if (now == stamp) value else value * 2f.pow(-(now - stamp).toFloat() / HALF_LIFE_MS)

        fun bump(now: Long, by: Float) {
            value = at(now) + by
            stamp = now
        }
    }

    /** Item id → use. */
    internal val items = HashMap<String, Decaying>()

    /** Typed query → item id → how often it was chosen for it. */
    internal val queries = HashMap<String, HashMap<String, Decaying>>()

    /** Item id → action id → use. */
    internal val actions = HashMap<String, HashMap<String, Decaying>>()

    init {
        store.load(this)
    }

    /** Current timestamp from this tracker's clock (call once per rank pass). */
    fun now(): Long = clock()

    /** How much [id] is used: a decayed count (0 if never). */
    @Synchronized
    fun frecency(id: String, now: Long = clock()): Float = items[id]?.at(now) ?: 0f

    /** The ids used more than once or lately enough to call usual, the most used first. */
    @Synchronized
    fun favourites(): List<String> {
        val now = clock()
        return items.entries.map { it.key to it.value.at(now) }.filter { it.second >= USUAL }.sortedByDescending { it.second }.map { it.first }
    }

    /** How strongly [id] was chosen for [query] (normalized): a decayed count, 0 if never. */
    @Synchronized
    fun memory(query: String, id: String, now: Long = clock()): Float = queries[query]?.get(id)?.at(now) ?: 0f

    /** Index into [item]'s actions of the one usually chosen (0 if none was ever chosen). */
    @Synchronized
    fun preferredAction(item: SearchItem): Int {
        val used = actions[item.id] ?: return 0
        val now = clock()
        var best = 0
        var bestValue = 0f
        for (i in item.actions.indices) {
            val v = used[item.actions[i].id]?.at(now) ?: continue
            if (v > bestValue) {
                bestValue = v
                best = i
            }
        }
        return best
    }

    /** [item] was used through [action], typed as [query] (normalized; empty when browsing or on home). */
    @Synchronized
    fun record(item: SearchItem, action: ItemAction, query: String) {
        val now = clock()
        items.getOrPut(item.id) { Decaying(0f, now) }.bump(now, 1f)
        actions.getOrPut(item.id) { HashMap() }.getOrPut(action.id) { Decaying(0f, now) }.bump(now, 1f)
        if (query.isNotEmpty()) {
            remember(query, item.id, now, 1f)
            for (end in query.length - 1 downTo MIN_PREFIX) remember(query.substring(0, end), item.id, now, PREFIX_CREDIT)
        }
        trim(now)
        store.save(this)
    }

    /** Forget everything learned: search starts again from match quality and the alphabet. */
    @Synchronized
    fun forget() {
        items.clear()
        queries.clear()
        actions.clear()
        store.save(this)
    }

    private fun remember(query: String, id: String, now: Long, by: Float) =
        queries.getOrPut(query) { HashMap() }.getOrPut(id) { Decaying(0f, now) }.bump(now, by)

    /** Keeps the store small: the weakest memories go first. */
    private fun trim(now: Long) {
        if (queries.size > MAX_QUERIES) {
            val weakest = queries.entries.sortedBy { e -> e.value.values.maxOfOrNull { it.at(now) } ?: 0f }
            for (i in 0 until queries.size - MAX_QUERIES) queries.remove(weakest[i].key)
        }
        if (items.size > MAX_ITEMS) {
            val weakest = items.entries.sortedBy { it.value.at(now) }.take(items.size - MAX_ITEMS).map { it.key }
            weakest.forEach { items.remove(it); actions.remove(it) }
        }
    }

    companion object {
        /** Item ids of apps are their app key with this prefix (see `AppEntry.id`). */
        const val APP_PREFIX = "app:"

        const val HALF_LIFE_DAYS = 30f
        private const val HALF_LIFE_MS = HALF_LIFE_DAYS * 24 * 60 * 60 * 1000

        /** Shorter prefixes of a chosen query learn it at this share of the credit. */
        private const val PREFIX_CREDIT = 0.5f
        private const val MIN_PREFIX = 1

        /** The least use (a decayed count) that makes something a habit. */
        private const val USUAL = 1.5f
        private const val MAX_QUERIES = 600
        private const val MAX_ITEMS = 800
    }
}
