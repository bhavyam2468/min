package dev.bhavyam.min.search

import java.util.Locale

/**
 * The one matcher used by every list that can be searched (apps, people, shortcuts, settings…).
 *
 * Rules, strongest first — every tier always outranks the next:
 *  1. the query is a prefix of the name
 *  2. the query starts at the beginning of a word inside the name
 *  3. every word of the query starts a word of the name, in order ("wh mom" → "WhatsApp: Mom")
 *  4. the query appears anywhere in the name
 *  5. exactly one typo (a wrong, missing or extra letter) against a prefix of the name
 *  6. exactly one typo against a prefix of any later word
 * Inside a tier, shorter names win. No subsequence matching, ever.
 *
 * Every tier is prefix-closed: if "abcd" matches a name, "abc" does too. So as the query grows a
 * result can only drop out, never reappear — the list cannot flicker to empty and back.
 * Typos are only considered from [MIN_TYPO_QUERY] letters, where one edit is still meaningful.
 */
object FuzzyMatcher {

    const val NO_MATCH = 0
    const val MIN_TYPO_QUERY = 3

    /** Scores are `tier × TIER − length penalty`; [tier] recovers the tier (higher is better). */
    const val TIER = 1000

    private const val PREFIX = 6 * TIER
    private const val WORD_START = 5 * TIER
    private const val WORDS = 4 * TIER
    private const val SUBSTRING = 3 * TIER
    private const val TYPO_PREFIX = 2 * TIER
    private const val TYPO_WORD = 1 * TIER
    private const val MAX_LENGTH_PENALTY = TIER - 1
    private val EMPTY = IntArray(0)

    /** Turn raw input into the form [score] expects. Call once per keystroke, not per item. */
    fun normalize(query: CharSequence): String = query.trim().toString().lowercase(Locale.ROOT)

    /** The tier of a [score] (6 prefix … 1 typo against a later word), 0 for [NO_MATCH]. */
    fun tier(score: Int) = (score + MAX_LENGTH_PENALTY) / TIER

    /** How long the name that got [score] is. */
    fun length(score: Int) = tier(score) * TIER - score

    /** Whether [score] is a name typed in full, [typed] letters. */
    fun isWhole(score: Int, typed: Int) = tier(score) == PREFIX / TIER && length(score) == typed

    /**
     * Score of [key] for an already [normalize]d, non-empty [query]; [NO_MATCH] if it does not match.
     * With [wordsOnly], it stops after tier 4 (words in order): weaker tiers aren't looked for, which
     * keeps long secondary keys (a chat's recent messages) cheap to score.
     */
    fun score(query: String, key: SearchKey, wordsOnly: Boolean = false): Int {
        val s = key.text
        val lengthPenalty = minOf(s.length, MAX_LENGTH_PENALTY)
        if (s.startsWith(query)) return PREFIX - lengthPenalty
        for (w in key.wordStarts) {
            if (w > 0 && s.startsWith(query, w)) return WORD_START - lengthPenalty
        }
        if (wordsInOrder(query, key)) return WORDS - lengthPenalty
        if (wordsOnly) return NO_MATCH
        if (s.contains(query)) return SUBSTRING - lengthPenalty
        if (query.length < MIN_TYPO_QUERY) return NO_MATCH
        for (w in key.wordStarts) {
            if (oneEditFromPrefix(query, s, w)) return (if (w == 0) TYPO_PREFIX else TYPO_WORD) - lengthPenalty
        }
        return NO_MATCH
    }

    /**
     * Where in [key] the [query] matched, as `[start, end)` pairs, for drawing the typed letters
     * stronger. It follows the same tiers as [score]; a typo marks the part of the word it matched
     * against. Empty when nothing matched. Only for display: it allocates, so call it per shown row,
     * never while ranking.
     */
    fun matchedRanges(query: String, key: SearchKey): IntArray {
        val s = key.text
        if (query.isEmpty()) return EMPTY
        if (s.startsWith(query)) return intArrayOf(0, query.length)
        for (w in key.wordStarts) {
            if (w > 0 && s.startsWith(query, w)) return intArrayOf(w, w + query.length)
        }
        wordRanges(query, key)?.let { return it }
        val at = s.indexOf(query)
        if (at >= 0) return intArrayOf(at, at + query.length)
        if (query.length < MIN_TYPO_QUERY) return EMPTY
        for (w in key.wordStarts) {
            if (oneEditFromPrefix(query, s, w)) return intArrayOf(w, minOf(s.length, w + query.length))
        }
        return EMPTY
    }

    /** [wordsInOrder]'s matches, one range per query word, or null when it doesn't match. */
    private fun wordRanges(q: String, key: SearchKey): IntArray? {
        val s = key.text
        val starts = key.wordStarts
        val out = ArrayList<Int>()
        var next = 0
        var i = 0
        while (i < q.length) {
            while (i < q.length && !q[i].isLetterOrDigit()) i++
            if (i == q.length) break
            var end = i
            while (end < q.length && q[end].isLetterOrDigit()) end++
            val found = (next until starts.size).firstOrNull { s.regionMatches(starts[it], q, i, end - i) } ?: return null
            out += starts[found]
            out += starts[found] + end - i
            next = found + 1
            i = end
        }
        return if (out.size >= 4) out.toIntArray() else null
    }

    /**
     * True if [q] has at least two words and each one starts a word of the name, each later than the
     * last. Walks the query in place (no splitting), so it allocates nothing.
     */
    private fun wordsInOrder(q: String, key: SearchKey): Boolean {
        val s = key.text
        val starts = key.wordStarts
        var next = 0 // first word of the name the next query word may start
        var words = 0
        var i = 0
        while (i < q.length) {
            while (i < q.length && !q[i].isLetterOrDigit()) i++
            if (i == q.length) break
            var end = i
            while (end < q.length && q[end].isLetterOrDigit()) end++
            var found = -1
            for (k in next until starts.size) {
                if (s.regionMatches(starts[k], q, i, end - i)) {
                    found = k
                    break
                }
            }
            if (found < 0) return false
            next = found + 1
            words++
            i = end
        }
        return words >= 2
    }

    /**
     * True if [q] is within one edit of some prefix of `s.substring(start)`. Only the first mismatch
     * needs checking: an edit anywhere earlier inside a run of equal letters is the same edit.
     */
    private fun oneEditFromPrefix(q: String, s: String, start: Int): Boolean {
        val n = q.length
        var i = 0
        while (i < n && start + i < s.length && q[i] == s[start + i]) i++
        if (i == n) return true
        val wrongLetter = start + n <= s.length && q.regionMatches(i + 1, s, start + i + 1, n - i - 1)
        val extraLetter = start + n - 1 <= s.length && q.regionMatches(i + 1, s, start + i, n - i - 1)
        val missingLetter = start + n + 1 <= s.length && q.regionMatches(i, s, start + i + 1, n - i)
        return wrongLetter || extraLetter || missingLetter
    }
}
