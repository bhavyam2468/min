package dev.bhavyam.min.haptics

/**
 * Decides whether a haptic plays right now and at what strength. Fast [Haptic.Step]s drop when
 * they would smear into the previous pulse and lighten when rapid; they never cut off a richer
 * haptic (like [Haptic.Do], [Haptic.Land] or [Haptic.Arm]) while it is still running.
 */
internal class HapticGate {

    private var lastHaptic: Haptic? = null
    private var lastAt = Long.MIN_VALUE
    private var lastPriority = 0
    private var busyUntil = Long.MIN_VALUE
    private var lastStepAt = Long.MIN_VALUE
    private var stepMinGap = MIN_STEP_GAP_MS

    /**
     * Returns the strength (0 … 1) to play [haptic] at, or [DROP] (< 0) to skip it.
     * [durationMs] is the recipe's total duration; [nowMs] is monotonic uptime in ms.
     */
    fun decide(haptic: Haptic, strength: Float, durationMs: Long, nowMs: Long): Float {
        val clamped = strength.coerceIn(0f, 1f)
        val prio = priorityOf(haptic)

        if (!isStep(haptic) && haptic == lastHaptic && lastAt != Long.MIN_VALUE && nowMs - lastAt < SAME_EVENT_DEBOUNCE_MS) {
            return DROP
        }

        if (isStep(haptic)) {
            if (lastPriority > 0 && nowMs < busyUntil) return DROP
            val minGap = maxOf(MIN_STEP_GAP_MS, durationMs + STEP_SETTLE_MS)
            if (lastStepAt != Long.MIN_VALUE) {
                val dt = nowMs - lastStepAt
                if (dt < stepMinGap) return DROP
                val effective = if (dt < RAPID_WINDOW_MS) {
                    val span = (RAPID_WINDOW_MS - stepMinGap).coerceAtLeast(1L)
                    val t = ((dt - stepMinGap).toFloat() / span).coerceIn(0f, 1f)
                    clamped * (RAPID_FLOOR + (1f - RAPID_FLOOR) * t)
                } else {
                    clamped
                }
                record(haptic, prio, durationMs, nowMs, minGap)
                return effective
            }
            record(haptic, prio, durationMs, nowMs, minGap)
            return clamped
        }

        if (prio < lastPriority && nowMs < busyUntil) return DROP

        record(haptic, prio, durationMs, nowMs, stepMinGap)
        return clamped
    }

    /** Clears cooldown state (called when the user switches profile). */
    fun reset() {
        lastHaptic = null
        lastAt = Long.MIN_VALUE
        lastPriority = 0
        busyUntil = Long.MIN_VALUE
        lastStepAt = Long.MIN_VALUE
        stepMinGap = MIN_STEP_GAP_MS
    }

    private fun record(haptic: Haptic, prio: Int, durationMs: Long, nowMs: Long, minGap: Long) {
        lastHaptic = haptic
        lastAt = nowMs
        lastPriority = prio
        if (isStep(haptic)) {
            lastStepAt = nowMs
            stepMinGap = minGap
            busyUntil = nowMs + minGap
        } else {
            busyUntil = nowMs + durationMs + TAIL_SETTLE_MS
        }
    }

    /** The small ones that come in runs. */
    private fun isStep(haptic: Haptic) = haptic == Haptic.Step || haptic == Haptic.Notch

    companion object {
        const val DROP = -1f

        /** Minimum spacing between two [Haptic.Step]s so the motor can stop between ticks. */
        const val MIN_STEP_GAP_MS = 22L

        /** Extra motor settle margin after a step's recipe duration. */
        const val STEP_SETTLE_MS = 14L

        /** Steps arriving sooner than this after the previous step lighten smoothly. */
        const val RAPID_WINDOW_MS = 95L

        /** Lightest scaling applied to rapid steps before they drop. */
        const val RAPID_FLOOR = 0.55f

        /** Settle margin after a non-step recipe so a trailing Step never cuts off its tail. */
        const val TAIL_SETTLE_MS = 16L

        /** Deduplicates identical non-step events fired on the same frame. */
        const val SAME_EVENT_DEBOUNCE_MS = 16L

        /** Higher-priority haptics are never cut off by lower-priority ones while active. */
        fun priorityOf(haptic: Haptic): Int = when (haptic) {
            Haptic.Step, Haptic.Notch -> 0
            Haptic.Open, Haptic.Close, Haptic.Arrive -> 1
            Haptic.Do, Haptic.On, Haptic.Off, Haptic.Lift, Haptic.Land, Haptic.Arm, Haptic.Disarm, Haptic.End, Haptic.No -> 2
        }
    }
}
