package dev.bhavyam.min.ui.home

import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore

/**
 * The springs that move one home block off its laid-out place: following a finger while it is
 * lifted, gliding to a new anchor (FLIP: start where it was seen, spring to where it now belongs),
 * the little pop when its style changes, and post-unlock arrival (a soft spring rise, subtle scale
 * settle, and per-row cascade when the block is a [GroupView]). [onMove] runs on every frame it
 * moves or scales.
 */
class BlockMotion(private val view: View, private val settings: SettingsStore, private val onMove: () -> Unit) {

    private val density = view.resources.displayMetrics.density
    private val x = Spring(PRECISION) { applyTransform() }
    private val y = Spring(PRECISION) { applyTransform() }

    /** How much home shrank the block to fit (≤ 1); lifts, pops and arrival scale on top of it. */
    var fit = 1f
        set(value) {
            if (field == value) return
            field = value
            applyTransform()
        }

    private var lifted = 1f
    private val scale = Spring(SCALE_PRECISION) { lifted = it; applyTransform() }

    /** Post-unlock arrival (0 hidden … 1 at rest). Only writes [View.setAlpha] while active so editor dimming stays untouched. */
    private var arrivalActive = false
    private var arrivalTriggered = false
    private val arrival = Spring(ARRIVAL_PRECISION) { applyTransform() }.also {
        it.onRest = {
            if (arrivalActive && it.value >= 1f) {
                arrivalActive = false
                arrivalTriggered = false
                view.alpha = 1f
                (view as? GroupView)?.setArrival(1f)
            }
        }
    }

    init {
        scale.snapTo(1f)
        arrival.snapTo(1f)
    }

    private fun applyTransform() {
        val a = arrival.value
        val rise = arrivalRise(a, Globals.Motion.ARRIVAL_RISE * density)
        val aScale = arrivalScale(a)
        view.translationX = x.value
        view.translationY = y.value + rise
        val s = lifted * fit * aScale
        view.scaleX = s
        view.scaleY = s
        if (arrivalActive) {
            val clamped = a.coerceIn(0f, 1f)
            view.alpha = clamped
            (view as? GroupView)?.setArrival(clamped)
        }
        onMove()
    }

    /** Head towards an offset from the laid-out position. */
    fun follow(dx: Float, dy: Float) {
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        x.animateTo(dx, spec)
        y.animateTo(dy, spec)
    }

    /** Raised under the finger (true) or set back down (false). */
    fun lift(up: Boolean) = scale.animateTo(if (up) Globals.Motion.LIFT_SCALE else 1f, settings.spring(SettingsRegistry.MOVE_MOTION))

    /** The layout just moved the view by ([dx], [dy]): keep it where it was seen and as fast as it was going, then glide home. */
    fun flip(dx: Float, dy: Float) {
        val vx = x.velocity
        val vy = y.velocity
        x.snapTo(x.value - dx)
        y.snapTo(y.value - dy)
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        x.animateTo(0f, spec, vx)
        y.animateTo(0f, spec, vy)
    }

    /** A quick dip and bounce back: "this changed". */
    fun pop() {
        scale.snapTo(POP_FROM)
        scale.animateTo(1f, settings.spring(SettingsRegistry.POPUP_MOTION))
    }

    /**
     * Post-unlock arrival driven by home's staggered [progress] (0 hidden … 1 here). Zero snaps the
     * block down and hidden; crossing above zero launches its own spring settle; jumping straight to
     * one snaps back to rest immediately.
     */
    fun arrive(progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) {
            arrivalActive = true
            arrivalTriggered = false
            arrival.snapTo(0f)
            return
        }
        if (p >= 1f && !arrivalTriggered) {
            arrivalActive = false
            arrival.snapTo(1f)
            view.alpha = 1f
            (view as? GroupView)?.setArrival(1f)
            return
        }
        if (!arrivalTriggered) {
            arrivalActive = true
            arrivalTriggered = true
            arrival.animateTo(1f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
        }
    }

    fun reset() {
        arrivalActive = false
        arrivalTriggered = false
        x.snapTo(0f)
        y.snapTo(0f)
        scale.snapTo(1f)
        arrival.snapTo(1f)
        view.alpha = 1f
        (view as? GroupView)?.setArrival(1f)
    }

    companion object {
        private const val PRECISION = 0.5f
        private const val SCALE_PRECISION = 0.0005f
        private const val ARRIVAL_PRECISION = 0.001f
        private const val POP_FROM = 0.94f
        private const val ARRIVE_SCALE_FROM = 0.96f

        /** Arrival scale factor for progress [p] (0 … 1, unclamped above 1 so gentle bounce carries through). */
        internal fun arrivalScale(p: Float): Float = ARRIVE_SCALE_FROM + (1f - ARRIVE_SCALE_FROM) * p

        /** Arrival vertical rise offset (px) for progress [p] and full rise [risePx]. */
        internal fun arrivalRise(p: Float, risePx: Float): Float = (1f - p) * risePx
    }
}
