package dev.bhavyam.min.search

/**
 * What the providers found for one query, before ranking. Reused across keystrokes: once it has
 * grown, collecting a query allocates nothing.
 */
class Hits {
    internal val items = ArrayList<SearchItem>()
    internal var scores = IntArray(INITIAL_CAPACITY)
    internal var providers = IntArray(INITIAL_CAPACITY)
    internal val offers = ArrayList<SearchItem>()
    internal var provider = 0

    val size get() = items.size

    /** The best score added so far: a source later in line can tell how well the phone already matched. */
    var best = FuzzyMatcher.NO_MATCH
        private set

    /** [item] matched with [score] (a [FuzzyMatcher] score, or [ANSWER]). */
    fun add(item: SearchItem, score: Int) {
        if (score == FuzzyMatcher.NO_MATCH || items.size == MAX_HITS) return
        val n = items.size
        if (n == scores.size) {
            scores = scores.copyOf(n * 2)
            providers = providers.copyOf(n * 2)
        }
        items += item
        scores[n] = score
        if (score > best) best = score
        providers[n] = provider
    }

    /** Scores every item of [catalog] against [query] and adds the matches. */
    fun matchAll(query: Query, catalog: List<SearchItem>) {
        for (i in catalog.indices) {
            val item = catalog[i]
            add(item, scoreOf(query, item))
        }
    }

    /** Something to do with the query itself ("search it on YouTube"): always offered, beside the bar. */
    fun offer(item: SearchItem) {
        offers += item
    }

    internal fun clear() {
        items.clear()
        offers.clear()
        best = FuzzyMatcher.NO_MATCH
    }

    companion object {
        /** An answer computed from the query (math, a conversion): it outranks every name match. */
        const val ANSWER = 7 * FuzzyMatcher.TIER

        /** Only something said in it matched: below every name that has the query in it. */
        const val MENTION = 2 * FuzzyMatcher.TIER + 1

        /** Far more than a screen can show; it only bounds a runaway provider. */
        const val MAX_HITS = 4096

        private const val INITIAL_CAPACITY = 256

        /**
         * How well [item] matches. Its first name counts in full. Its other names (a setting's
         * everyday words, "WhatsApp Mom" for a chat) only count when every typed word starts one of
         * their words, and even then rank below anything whose own name matched — so "wh" lists
         * WhatsApp before every WhatsApp chat, and "sp" doesn't find Wi-Fi through "hotspot".
         */
        fun scoreOf(query: Query, item: SearchItem): Int {
            val keys = item.keys
            if (keys.isEmpty()) return FuzzyMatcher.NO_MATCH
            var best = FuzzyMatcher.score(query.normalized, keys[0])
            for (k in 1 until keys.size) {
                val score = FuzzyMatcher.score(query.normalized, keys[k], wordsOnly = true)
                val tier = FuzzyMatcher.tier(score)
                if (tier < ALSO_TIER) continue
                // The name itself, typed without its hyphen: as good as the name.
                if (FuzzyMatcher.isWhole(score, query.normalized.length) && keys[k].spells(keys[0])) return score
                best = maxOf(best, score - (tier - ALSO_TIER) * FuzzyMatcher.TIER)
            }
            if (best == FuzzyMatcher.NO_MATCH && item.mentions?.let { FuzzyMatcher.score(query.normalized, it, wordsOnly = true) != FuzzyMatcher.NO_MATCH } == true) return MENTION
            return best
        }

        /** The tier other names match at, at best (words in order). */
        private const val ALSO_TIER = 4
    }
}
