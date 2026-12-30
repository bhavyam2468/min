package dev.bhavyam.min.search

import java.util.Arrays

/**
 * Turns a query into what the search screen shows: one [top] hit, then [sections] of the rest, each
 * under its kind's label. Pure and synchronous, so the screen and the adb `search` command always
 * agree. Collecting and ranking a query allocates nothing once the buffers have grown.
 *
 * Ranking, strongest rule first:
 *  1. the match tier ([FuzzyMatcher]: prefix › word start › words in order › substring › typo);
 *     answers (math, conversions) sit above every name;
 *  2. what was chosen before for this query (and, more weakly, for its longer forms), weighted
 *     over 3. how much the item is used overall;
 *  4. a name typed in full;
 *  5. provider order, so apps come first and settings last, then shorter names first.
 * What only mentions the query (a message) is listed, but is never the top hit.
 * Learning reorders a tier but never lifts a worse match over a better one, so results stay
 * explainable. When something matches well, one-typo matches are dropped as noise. What the user
 * hid is found only by its whole name.
 */
class SearchEngine(
    private val providers: List<SearchProvider>,
    val usage: Usage,
    /** The ids pinned to the empty search, in order. */
    private val pinned: () -> List<String> = { emptyList() },
    private val rules: () -> Rules = { Rules() },
) {

    /** The user's choices about results: rows of each kind, whether a typo is forgiven, whether picks are learned, and the ids hidden. */
    class Rules(
        val rows: Int = 3,
        val typos: Boolean = true,
        val learns: Boolean = true,
        val hidden: List<String> = emptyList(),
        /** Whether the empty search may offer the thing with this id, when it is one the user keeps going back to. */
        val suggests: (String) -> Boolean = { false },
    )

    /** A labelled group of results. [hidden] more matched than are shown. */
    class Section {
        var category: Category? = null
            internal set
        val items = ArrayList<SearchItem>()
        var hidden = 0
            internal set
    }

    /** Immutable copy of one section, safe to hand from the search thread to the UI thread. */
    class SectionSnapshot(val category: Category?, val items: List<SearchItem>, val hidden: Int)

    /** Immutable result of one query, safe to render on the UI thread while another query runs. */
    class Snapshot(
        val query: Query,
        val top: SearchItem?,
        val sections: List<SectionSnapshot>,
        val offers: List<SearchItem>,
    ) {
        companion object {
            /** Nothing typed and nothing pinned: nothing shown. */
            val EMPTY = Snapshot(Query(""), null, emptyList(), emptyList())
        }
    }

    @Volatile
    var query = Query("")
        private set

    /** The best result: what Enter runs. Null for the empty query, which shows only what is pinned. */
    var top: SearchItem? = null
        private set

    /** Everything else, best section first. The list and its sections are reused between queries. */
    val sections: List<Section> get() = shown

    /**
     * Places to send the query itself ("the web", "YouTube"), in the user's order: offered beside the
     * search bar, not among the matches. When nothing matched, the first is also the [top] hit.
     */
    val offers: List<SearchItem> get() = hits.offers

    /** Everything that says how something is right now, from every source. */
    val live: List<SearchItem> get() = providers.flatMap { it.live }

    /** Every source, by label, with the ones that can't answer right now marked (for adb `status`). */
    val sourceLabels: List<String> get() = providers.map { it.category.label + if (it.isAvailable) "" else " (off)" }

    /** A section the user asked to see in full (by its category id), until the query changes. */
    private var expanded: String? = null

    private val hits = Hits()
    private var packed = LongArray(INITIAL_CAPACITY)
    private val pool = ArrayList<Section>()
    private val shown = ArrayList<Section>()

    /**
     * Match and rank [raw]. When [fastOnly] is true, only [SearchProvider.isFast] sources (apps,
     * calculator, typed patterns, bar offers) run — used for 1–3 letter queries while the user is
     * still typing so heavy catalogs don't flood and stall the first few keystrokes.
     */
    @Synchronized
    fun search(raw: CharSequence, fastOnly: Boolean = false) {
        val next = Query(raw)
        if (next.normalized != query.normalized) expanded = null
        query = next
        if (query.isEmpty) {
            top = null
            hits.clear()
            releaseSections()
            showPinned()
            showUsual()
            return
        }
        collect(fastOnly)
        rank()
    }

    /** Runs [search] and returns an immutable [Snapshot] for the UI thread. */
    @Synchronized
    fun searchSnapshot(raw: CharSequence, fastOnly: Boolean = false): Snapshot {
        search(raw, fastOnly)
        return currentSnapshot()
    }

    /** Immutable snapshot of what the engine currently holds. */
    @Synchronized
    fun currentSnapshot(): Snapshot = Snapshot(
        query = query,
        top = top,
        sections = shown.map { SectionSnapshot(it.category, ArrayList(it.items), it.hidden) },
        offers = ArrayList(hits.offers),
    )

    /**
     * The item with this [id] from the first source that can find it again, or null (an answer, or a
     * thing that is gone). A source switched off in search still finds: what the user put on home or
     * pinned stays there.
     */
    fun find(id: String): SearchItem? {
        for (p in providers) p.find(id)?.let { return it }
        return null
    }

    /** Re-run the current query (after a source changed underneath it). */
    @Synchronized
    fun refresh() = search(query.text)

    /** Show every match of [category]'s section, not just the first few. */
    @Synchronized
    fun expand(category: Category) {
        expanded = category.id
        refresh()
    }

    /** [item] was chosen from the results through [action]: learn it, for the query it was found by. */
    fun chose(item: SearchItem, action: ItemAction) {
        if (rules().learns) usage.record(item, action, query.normalized)
    }

    /** [item] was used outside search (a row on home, adb): it counts as use, but no query found it. */
    fun used(item: SearchItem, action: ItemAction) {
        if (rules().learns) usage.record(item, action, "")
    }

    /** [item]'s actions with the usual one first: what a first tap offers, preselected. */
    fun defaultAction(item: SearchItem): Int = usage.preferredAction(item)

    // ---------------------------------------------------------------- ranking

    private fun collect(fastOnly: Boolean) {
        hits.clear()
        for (i in providers.indices) {
            val p = providers[i]
            if (!p.isAvailable || (fastOnly && !p.isFast)) continue
            hits.provider = i
            p.query(query, hits)
        }
    }

    private fun rank() {
        val rules = rules()
        val n = hits.size
        if (packed.size < n) packed = LongArray(n)
        var bestNameTier = 0
        var answered = false
        for (i in 0 until n) {
            val t = FuzzyMatcher.tier(hits.scores[i])
            if (hits.scores[i] >= Hits.ANSWER) answered = true else if (t > bestNameTier) bestNameTier = t
        }
        // When something matches well, weak matches are noise: typos always, and with one or two
        // letters typed, letters found mid-word too ("sp" finding "Display"). When the query was
        // understood as a question ("7am", "12*7"), names that only hold it somewhere are noise too.
        val noise = when {
            bestNameTier >= CLEAN_TIER && query.normalized.length < SHORT_QUERY -> SUBSTRING_TIER
            answered -> SUBSTRING_TIER
            bestNameTier >= CLEAN_TIER -> TYPO_TIER
            else -> 0
        }
        val dropped = if (rules.typos) noise else maxOf(noise, TYPO_TIER)
        var m = 0
        val now = usage.now()
        for (i in 0 until n) {
            val score = hits.scores[i]
            val tier = FuzzyMatcher.tier(score)
            if (tier <= dropped) continue
            val id = hits.items[i].id
            val whole = FuzzyMatcher.isWhole(score, query.normalized.length)
            if (!whole && id in rules.hidden) continue
            val learned = if (rules.learns) MEMORY_WEIGHT * usage.memory(query.normalized, id, now) + usage.frecency(id, now) else 0f
            val q = (learned * LEARNED_SCALE).toLong().coerceIn(0L, LEARNED_MAX)
            // Answers say themselves which is best, whatever source they come from.
            val source = if (score >= Hits.ANSWER) 0 else hits.providers[i].coerceAtMost(LAST_SOURCE)
            val within = (FuzzyMatcher.TIER - 1 - FuzzyMatcher.length(score)).toLong()
            packed[m++] = (tier.toLong() shl TIER_SHIFT) or (q shl LEARNED_SHIFT) or ((if (whole) 1L else 0L) shl WHOLE_SHIFT) or
                ((LAST_SOURCE - source).toLong() shl SOURCE_SHIFT) or (within shl WITHIN_SHIFT) or (INDEX_MASK - i)
        }
        Arrays.sort(packed, 0, m)

        releaseSections()
        top = null
        for (k in m - 1 downTo 0) {
            val i = (INDEX_MASK - (packed[k] and INDEX_MASK)).toInt()
            val item = hits.items[i]
            if (top == null && hits.scores[i] != Hits.MENTION) {
                top = item
                continue
            }
            place(item, providers[hits.providers[i]].category, rules.rows)
        }
        if (top == null) top = hits.offers.firstOrNull()
    }

    /** Everything pinned that can still be found, in one section, the latest pinned nearest the field. */
    private fun showPinned() {
        val ids = pinned()
        if (ids.isEmpty()) return
        for (i in ids.indices.reversed()) {
            val item = find(ids[i]) ?: continue
            val s = shown.firstOrNull() ?: obtain(PINNED)
            s.items += item
        }
    }

    /** Under what is pinned, what the user keeps going back to, the most used nearest the field. */
    private fun showUsual() {
        val rules = rules()
        val pins = pinned()
        var section: Section? = null
        for (id in usage.favourites()) {
            if (!rules.suggests(id) || id in rules.hidden || id in pins) continue
            val item = find(id) ?: continue
            val s = section ?: obtain(USUAL).also { section = it }
            s.items += item
            if (s.items.size == USUAL_ROWS) return
        }
    }

    private fun place(item: SearchItem, category: Category, rows: Int) {
        var section: Section? = null
        for (k in shown.indices) if (shown[k].category === category) section = shown[k]
        val s = section ?: obtain(category)
        val cap = if (category.id == expanded) EXPANDED_ROWS else if (shown.indexOf(s) < OPEN_SECTIONS) rows else 0
        if (s.items.size < cap) s.items += item else s.hidden++
    }

    private fun obtain(category: Category): Section {
        val s = if (shown.size < pool.size) pool[shown.size] else Section().also(pool::add)
        s.category = category
        s.items.clear()
        s.hidden = 0
        shown += s
        return s
    }

    private fun releaseSections() = shown.clear()

    private companion object {
        val PINNED = Category("pinned", "Pinned")
        val USUAL = Category("usual", "Usual")
        const val USUAL_ROWS = 4

        /** The best few kinds show their rows; the rest only say how many they have, until asked. */
        const val OPEN_SECTIONS = 3

        const val EXPANDED_ROWS = 24

        /** Query memory counts this much more than general use. */
        const val MEMORY_WEIGHT = 3f

        /** With a match at this tier (words in order) or better, weaker matches are noise. */
        const val CLEAN_TIER = 4
        const val SUBSTRING_TIER = 3
        const val TYPO_TIER = 2
        const val SHORT_QUERY = 3

        // One long per hit, so a primitive sort ranks them: tier · learned · typed in full · source · length · index.
        const val TIER_SHIFT = 60
        const val LEARNED_SHIFT = 32
        const val WHOLE_SHIFT = 31
        const val SOURCE_SHIFT = 26
        const val WITHIN_SHIFT = 16
        const val LEARNED_MAX = (1L shl (TIER_SHIFT - LEARNED_SHIFT)) - 1
        const val LAST_SOURCE = (1 shl (WHOLE_SHIFT - SOURCE_SHIFT)) - 1
        const val LEARNED_SCALE = 1024f
        const val INDEX_MASK = 0xFFFFL
        const val INITIAL_CAPACITY = 512
    }
}
