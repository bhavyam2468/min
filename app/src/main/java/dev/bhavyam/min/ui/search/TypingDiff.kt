package dev.bhavyam.min.ui.search

/**
 * Classifies a text change between two snapshots into the smallest visual edit, trimming any
 * unchanged prefix and suffix (which Gboard frequently re-emits during composing, swipe, and
 * autocorrect) while keeping UTF-16 surrogate pairs, combining marks, and emoji clusters intact.
 */
object TypingDiff {

    enum class Kind {
        /** No visible text change (for example, a composing underline toggled). */
        NONE,
        /** One visual character (or emoji cluster) inserted. */
        INSERT_CHAR,
        /** Multiple visual characters inserted (paste, swipe word, accepted completion). */
        INSERT_SWEEP,
        /** One visual character (or emoji cluster) deleted. */
        DELETE_CHAR,
        /** Multiple visual characters deleted (selection delete, cut, clear). */
        DELETE_RANGE,
        /** Characters replaced in place (autocorrect, paste over selection). */
        REPLACE,
    }

    /** Immutable edit summary for callers and tests. */
    data class Edit(
        val kind: Kind,
        val start: Int,
        val removedEnd: Int,
        val insertedEnd: Int,
        val insertedClusters: Int,
        val removedClusters: Int,
    ) {
        val removedCount: Int get() = removedEnd - start
        val insertedCount: Int get() = insertedEnd - start
    }

    /** Reusable edit holder for zero-allocation diffing on the typing hot path. */
    class MutableEdit {
        var kind: Kind = Kind.NONE
        var start: Int = 0
        var removedEnd: Int = 0
        var insertedEnd: Int = 0
        var insertedClusters: Int = 0
        var removedClusters: Int = 0

        val removedCount: Int get() = removedEnd - start
        val insertedCount: Int get() = insertedEnd - start

        fun set(kind: Kind, start: Int, removedEnd: Int, insertedEnd: Int, insertedClusters: Int, removedClusters: Int) {
            this.kind = kind
            this.start = start
            this.removedEnd = removedEnd
            this.insertedEnd = insertedEnd
            this.insertedClusters = insertedClusters
            this.removedClusters = removedClusters
        }

        fun toEdit(): Edit = Edit(kind, start, removedEnd, insertedEnd, insertedClusters, removedClusters)
    }

    /** Computes the smallest visual [Edit] from [before] to [after]. */
    fun diff(before: CharSequence, after: CharSequence, cursorAfter: Int = -1): Edit {
        val out = MutableEdit()
        diffInto(before, after, out, cursorAfter)
        return out.toEdit()
    }

    /**
     * Computes the smallest visual edit from [before] to [after] into [out] without allocating.
     * When [cursorAfter] is known (0..after.length), repeated-character edits (such as inserting
     * or deleting one `'a'` inside `"aaa"`) align to the cursor rather than the end of the run.
     */
    fun diffInto(before: CharSequence, after: CharSequence, out: MutableEdit, cursorAfter: Int = -1) {
        val beforeLen = before.length
        val afterLen = after.length
        val minLen = minOf(beforeLen, afterLen)

        var prefix = 0
        while (prefix < minLen && before[prefix] == after[prefix]) prefix++

        if (prefix == beforeLen && prefix == afterLen) {
            out.set(Kind.NONE, prefix, prefix, prefix, 0, 0)
            return
        }

        // Never split a surrogate pair, combining mark, or emoji cluster at the prefix boundary.
        while (prefix > 0 && (!isClusterBoundary(before, prefix) || !isClusterBoundary(after, prefix))) {
            prefix--
        }

        var suffix = 0
        val maxSuffix = minOf(beforeLen - prefix, afterLen - prefix)
        while (suffix < maxSuffix && before[beforeLen - 1 - suffix] == after[afterLen - 1 - suffix]) {
            suffix++
        }

        // Never split a cluster at the suffix boundary.
        while (suffix > 0 && (!isClusterBoundary(before, beforeLen - suffix) || !isClusterBoundary(after, afterLen - suffix))) {
            suffix--
        }

        var start = prefix
        var removedEnd = beforeLen - suffix
        var insertedEnd = afterLen - suffix

        // Align identical-character runs (e.g. inserting 'a' at index 0 of "aa") to the cursor.
        if (cursorAfter in 0..afterLen) {
            if (removedEnd == start && insertedEnd > start && cursorAfter < insertedEnd) {
                while (insertedEnd > cursorAfter && start > 0 && before[start - 1] == after[insertedEnd - 1]) {
                    val prevStart = prevClusterStart(before, start, 0)
                    val step = start - prevStart
                    if (step <= 0 || insertedEnd - step < cursorAfter) break
                    if (!regionEquals(before, prevStart, after, insertedEnd - step, step)) break
                    start -= step
                    removedEnd -= step
                    insertedEnd -= step
                }
            } else if (insertedEnd == start && removedEnd > start && cursorAfter < start) {
                while (start > cursorAfter && start > 0 && before[start - 1] == before[removedEnd - 1]) {
                    val prevStart = prevClusterStart(before, start, 0)
                    val step = start - prevStart
                    if (step <= 0 || start - step < cursorAfter) break
                    if (!regionEquals(before, prevStart, before, removedEnd - step, step)) break
                    start -= step
                    removedEnd -= step
                    insertedEnd -= step
                }
            }
        }

        val removedCount = removedEnd - start
        val insertedCount = insertedEnd - start
        val removedClusters = if (removedCount > 0) countClusters(before, start, removedEnd) else 0
        val insertedClusters = if (insertedCount > 0) countClusters(after, start, insertedEnd) else 0

        val kind = when {
            removedCount == 0 && insertedCount == 0 -> Kind.NONE
            removedCount == 0 && insertedClusters == 1 -> Kind.INSERT_CHAR
            removedCount == 0 -> Kind.INSERT_SWEEP
            insertedCount == 0 && removedClusters == 1 -> Kind.DELETE_CHAR
            insertedCount == 0 -> Kind.DELETE_RANGE
            else -> Kind.REPLACE
        }
        out.set(kind, start, removedEnd, insertedEnd, insertedClusters, removedClusters)
    }

    /** Counts visual grapheme clusters in [cs] over `[start, end)`. */
    fun countClusters(cs: CharSequence, start: Int, end: Int): Int {
        var count = 0
        var i = start
        while (i < end) {
            i = nextClusterEnd(cs, i, end)
            count++
        }
        return count
    }

    /** End offset (exclusive, capped at [end]) of the visual cluster starting at [index]. */
    fun nextClusterEnd(cs: CharSequence, index: Int, end: Int = cs.length): Int {
        if (index >= end) return end
        var i = index + Character.charCount(Character.codePointAt(cs, index))
        while (i < end && !isClusterBoundary(cs, i)) {
            i += Character.charCount(Character.codePointAt(cs, i))
        }
        return i.coerceAtMost(end)
    }

    /** Start offset (at least [start]) of the visual cluster ending at [index]. */
    fun prevClusterStart(cs: CharSequence, index: Int, start: Int = 0): Int {
        if (index <= start) return start
        var i = index - Character.charCount(Character.codePointBefore(cs, index))
        while (i > start && !isClusterBoundary(cs, i)) {
            i -= Character.charCount(Character.codePointBefore(cs, i))
        }
        return i.coerceAtLeast(start)
    }

    /** Whether [index] sits cleanly between two visual clusters in [cs]. */
    fun isClusterBoundary(cs: CharSequence, index: Int): Boolean {
        if (index <= 0 || index >= cs.length) return true
        if (Character.isLowSurrogate(cs[index]) && Character.isHighSurrogate(cs[index - 1])) return false
        val cp = Character.codePointAt(cs, index)
        val prev = Character.codePointBefore(cs, index)
        if (prev == ZWJ || cp == ZWJ) return false
        if (cp == VARIATION_TEXT || cp == VARIATION_EMOJI || cp == KEYCAP) return false
        if (cp in SKIN_TONE_START..SKIN_TONE_END) return false
        if (cp in TAG_START..TAG_END) return false
        val type = Character.getType(cp)
        if (type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt()
        ) return false
        if (isRegionalIndicator(cp) && isRegionalIndicator(prev)) {
            var count = 0
            var pos = index
            while (pos > 0) {
                val c = Character.codePointBefore(cs, pos)
                if (!isRegionalIndicator(c)) break
                count++
                pos -= Character.charCount(c)
            }
            if (count % 2 == 1) return false
        }
        return true
    }

    /**
     * Left-to-right progress (0..1) of element [index] out of [total] during a single-spring sweep
     * whose normalized progress is [globalProgress]. [band] is the fraction of the sweep width each
     * item takes to travel from 0 to 1.
     */
    fun sweepProgress(globalProgress: Float, index: Int, total: Int, band: Float = DEFAULT_SWEEP_BAND): Float {
        if (total <= 1) return globalProgress.coerceIn(0f, 1f)
        val u = index.toFloat() / (total - 1).toFloat()
        return ((globalProgress * (1f + band) - u) / band).coerceIn(0f, 1f)
    }

    /**
     * Per-item staggered arrival progress (0..1) of [index] out of [total] from a single spring at
     * [globalProgress]. Keeps overshoot values gently clamped to 0..1 for alpha/scale safety.
     */
    fun staggerProgress(globalProgress: Float, index: Int, total: Int, band: Float = DEFAULT_STAGGER_BAND): Float =
        sweepProgress(globalProgress, index, total, band)

    /**
     * Keeps an inline [completion] steady when the user types the next matching letter(s) of it,
     * returning the remaining suffix; returns `""` once typing diverges or backspaces.
     */
    fun advanceCompletion(completion: String, before: CharSequence, after: CharSequence): String {
        if (completion.isEmpty() || after.length <= before.length) return ""
        val added = after.length - before.length
        if (added > completion.length) return ""
        for (i in 0 until before.length) {
            if (before[i] != after[i]) return ""
        }
        for (i in 0 until added) {
            if (!after[before.length + i].equals(completion[i], ignoreCase = true)) return ""
        }
        return completion.substring(added)
    }

    private fun isRegionalIndicator(cp: Int) = cp in REGIONAL_START..REGIONAL_END

    private fun regionEquals(a: CharSequence, aStart: Int, b: CharSequence, bStart: Int, len: Int): Boolean {
        for (i in 0 until len) if (a[aStart + i] != b[bStart + i]) return false
        return true
    }

    private const val ZWJ = 0x200D
    private const val VARIATION_TEXT = 0xFE0E
    private const val VARIATION_EMOJI = 0xFE0F
    private const val KEYCAP = 0x20E3
    private const val SKIN_TONE_START = 0x1F3FB
    private const val SKIN_TONE_END = 0x1F3FF
    private const val TAG_START = 0xE0020
    private const val TAG_END = 0xE007F
    private const val REGIONAL_START = 0x1F1E6
    private const val REGIONAL_END = 0x1F1FF

    /** Width of the moving front during a paste/completion sweep, as a fraction of the total span. */
    const val DEFAULT_SWEEP_BAND = 0.42f

    /** Width of the stagger window for bar buttons arriving together. */
    const val DEFAULT_STAGGER_BAND = 0.55f
}
