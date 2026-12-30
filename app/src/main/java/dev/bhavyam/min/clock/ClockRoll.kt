package dev.bhavyam.min.clock

import kotlin.math.max
import kotlin.math.min

/**
 * Pure character-diff, anchor-relative layout, and rolling-progress math shared by the clock and
 * home's live status values. Kept free of Android classes so every case is unit-tested on the JVM,
 * and written to mutate pre-allocated holders so drawing and ticks stay allocation-free.
 */
object ClockRoll {

    /** Total phase stagger across a multi-character roll (e.g. `9:59 → 10:00`), capped so rolls stay brisk. */
    private const val STAGGER_STEP = 0.055f
    private const val MAX_STAGGER = 0.16f

    /** Outgoing characters finish fading slightly past midpoint; incoming characters emerge quickly. */
    private const val OUT_FADE_RATE = 1.45f
    private const val IN_FADE_LEAD = 0.12f

    /** Longest gap (s) between ticks that still rolls; anything longer means the screen was off. */
    const val MAX_ANIMATED_GAP_SECONDS = 90L

    /**
     * Unchanged prefix and suffix lengths between two strings, never overlapping and never splitting
     * a UTF-16 surrogate pair. Reused in place to avoid per-tick allocations.
     */
    class Diff {
        var prefix = 0
            private set
        var suffix = 0
            private set
        var oldLength = 0
            private set
        var newLength = 0
            private set

        val hasChange: Boolean get() = oldLength != newLength || prefix + suffix < oldLength
        val oldChangedStart: Int get() = prefix
        val oldChangedEnd: Int get() = oldLength - suffix
        val newChangedStart: Int get() = prefix
        val newChangedEnd: Int get() = newLength - suffix
        val oldChangedLength: Int get() = oldChangedEnd - oldChangedStart
        val newChangedLength: Int get() = newChangedEnd - newChangedStart

        fun compute(old: String, new: String) {
            oldLength = old.length
            newLength = new.length
            val minLen = min(oldLength, newLength)
            var pre = 0
            while (pre < minLen && old[pre] == new[pre]) pre++
            if (pre > 0 && pre < minLen && Character.isHighSurrogate(old[pre - 1])) pre--
            var suf = 0
            val rem = minLen - pre
            while (suf < rem && old[oldLength - 1 - suf] == new[newLength - 1 - suf]) suf++
            if (suf > 0 && suf < rem && Character.isLowSurrogate(old[oldLength - suf])) suf--
            prefix = pre
            suffix = suf
        }

        fun reset(length: Int) {
            prefix = length
            suffix = 0
            oldLength = length
            newLength = length
        }
    }

    /** Convenience pure diff for tests. */
    fun diff(old: String, new: String): Diff = Diff().apply { compute(old, new) }

    /** Number of Unicode code points in [text] inside `[start, end)`. */
    fun codePointCount(text: String, start: Int, end: Int): Int {
        var count = 0
        var i = start
        while (i < end) {
            i += Character.charCount(Character.codePointAt(text, i))
            count++
        }
        return count
    }

    /**
     * Converts a line-local [x] into coordinates relative to the clock's fixed screen anchor for
     * [column] (0 left · 1 centre · 2 right). Independent of overall view width, so unchanged
     * characters stay anchored on frame 0 even when the line widens or narrows (`9:59 → 10:00`).
     */
    fun anchorRelX(x: Float, lineWidth: Float, column: Int): Float = when (column) {
        0 -> x
        1 -> x - lineWidth * 0.5f
        else -> x - lineWidth
    }

    /** Linear interpolation from [a] to [b] at [t] (unclamped so spring overshoot carries through). */
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /**
     * Maps the [ordinal]-th character out of [count] across `[startX, endX]` when old and new
     * changed runs differ in length (e.g. `"9"` → `"10"`, `"Mon"` → `"Tues"`).
     */
    fun mappedSlotX(ordinal: Int, count: Int, startX: Float, endX: Float): Float {
        if (count <= 1) return startX
        val span = endX - startX
        return startX + span * (ordinal.toFloat() / count.toFloat())
    }

    /**
     * Per-character progress for rolling slot [order] out of [total] driven by a single spring
     * [globalProgress]. Clamped at 0 before the character's stagger delay, left unclamped above 1
     * so spring bounce settles naturally.
     */
    fun charProgress(globalProgress: Float, order: Int, total: Int): Float {
        if (total <= 1) return max(0f, globalProgress)
        val totalDelay = min(MAX_STAGGER, (total - 1) * STAGGER_STEP)
        val delay = totalDelay * (order.toFloat() / (total - 1).toFloat())
        val scale = 1f - delay
        return if (scale <= 0f) max(0f, globalProgress) else max(0f, (globalProgress - delay) / scale)
    }

    /** Smooth opacity for a character rolling up and out at [localProgress]. */
    fun outAlpha(localProgress: Float): Float {
        val remain = (1f - localProgress * OUT_FADE_RATE).coerceIn(0f, 1f)
        return remain * remain
    }

    /** Smooth opacity for a character rising up and in at [localProgress]. */
    fun inAlpha(localProgress: Float): Float {
        val u = ((localProgress - IN_FADE_LEAD) / (1f - IN_FADE_LEAD)).coerceIn(0f, 1f)
        return u * (2f - u)
    }

    /**
     * Whether a clock update should roll rather than snap: only on a live tick while the clock was
     * already shown on an interactive screen within [MAX_ANIMATED_GAP_SECONDS] of the last update.
     */
    fun shouldAnimate(
        isTick: Boolean,
        isVisible: Boolean,
        wasVisible: Boolean,
        isInteractive: Boolean,
        elapsedSeconds: Long,
    ): Boolean = isTick && isVisible && wasVisible && isInteractive && elapsedSeconds in 0L..MAX_ANIMATED_GAP_SECONDS
}
