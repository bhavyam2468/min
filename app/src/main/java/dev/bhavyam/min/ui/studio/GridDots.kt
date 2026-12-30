package dev.bhavyam.min.ui.studio

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Grid
import dev.bhavyam.min.theme.Theme
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Home's grid points as a living field of dots, while a block is moved or the grid itself is set.
 * They ripple out from the finger, and swell near what it holds. A dot where the block can't go
 * (it would touch another) is hollow. The dot the block's centre snaps onto pulses and gives way to a
 * hairline across and down through it, to line other things up by. When the grid gets finer its dots split
 * into the new ones, and merge back when it gets coarser.
 */
class GridDots(private val settings: SettingsStore, private val d: Float, private val redraw: () -> Unit) {

    // each dot: where it goes, where it glides from, and whether the block may go there
    private val x = FloatArray(MOST)
    private val y = FloatArray(MOST)
    private val fromX = FloatArray(MOST)
    private val fromY = FloatArray(MOST)
    private val open = BooleanArray(MOST)
    private var count = 0

    // the coarser grid the dots are merging into, taken over once they have
    private val nextX = FloatArray(MOST)
    private val nextY = FloatArray(MOST)
    private var nextCount = 0

    private var focusX = 0f
    private var focusY = 0f
    private var active = NONE

    /** The box the guide lines span. */
    private val box = RectF()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d
    }

    /** 0 gone … 1 all here, nearest the finger first. */
    private val shown = Spring(PRECISION) { redraw() }

    /** 0 every dot where it glides from … 1 where it goes. */
    private val glide = Spring(PRECISION) { redraw() }.also { it.onRest = ::merged }

    /** How much dots near the focus swell: 1 while a finger is down. */
    private val swell = Spring(PRECISION) { redraw() }

    /** 1 at the moment of snapping onto a dot … 0. */
    private val pulse = Spring(PRECISION) { redraw() }
    private val guides = Spring(PRECISION) { redraw() }

    val isShown get() = shown.target > 0f

    /** Whether a dot holds the block's centre right now. */
    val isHolding get() = active != NONE

    fun applyTheme(theme: Theme) {
        fill.color = theme.text
        line.color = theme.text
    }

    /** Shows [n] points, rippling out from ([atX], [atY]); [free] says which ones the block can go to; guides span [box]. */
    fun show(points: Array<PointF>, free: BooleanArray, n: Int, atX: Float, atY: Float, box: RectF) {
        focus(atX, atY)
        this.box.set(box)
        take(points, n)
        for (i in 0 until n) open[i] = free[i]
        active = NONE
        guides.snapTo(0f)
        glide.snapTo(1f)
        if (!isShown) shown.snapTo(0f)
        shown.animateTo(1f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
        touch(true)
    }

    /** The grid changed under the finger: dots split into the [n] new [points], or merge into them. */
    fun change(points: Array<PointF>, n: Int) {
        merged()
        nextCount = 0
        if (n >= count) {
            // Finer: each new dot leaves the old one nearest it.
            for (i in 0 until n) {
                val k = nearest(points[i].x, points[i].y, x, y, count)
                fromX[i] = x[k]
                fromY[i] = y[k]
            }
            take(points, n)
        } else {
            // Coarser: each old dot goes to the new one nearest it; then only those are left.
            for (i in 0 until n) {
                nextX[i] = points[i].x
                nextY[i] = points[i].y
            }
            nextCount = n
            for (i in 0 until count) {
                val k = nearest(x[i], y[i], nextX, nextY, n)
                fromX[i] = x[i]
                fromY[i] = y[i]
                x[i] = nextX[k]
                y[i] = nextY[k]
            }
        }
        open.fill(true)
        glide.snapTo(0f)
        glide.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    fun hide() {
        if (!isShown) return
        touch(false)
        snap(NONE)
        shown.animateTo(0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    /** Where dots swell: the finger, or the centre of the block it carries. */
    fun focus(x: Float, y: Float) {
        focusX = x
        focusY = y
        if (isShown) redraw()
    }

    /** A finger is down on the field, or lifted. */
    fun touch(down: Boolean) = swell.animateTo(if (down) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))

    /** The block's centre is held by dot [i] now ([NONE]: by none). */
    fun snap(i: Int) {
        if (i == active) return
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        if (i != NONE) {
            active = i
            pulse.snapTo(1f)
            pulse.animateTo(0f, spec)
        }
        guides.animateTo(if (i == NONE) 0f else 1f, spec)
        if (i == NONE) active = NONE
    }

    /** Draws the field; the guides leave [block], the one being held, clear (null: none is). */
    fun draw(canvas: Canvas, block: RectF?) {
        val here = shown.value.coerceIn(0f, 1f)
        if (here <= 0f || count == 0) return
        if (active != NONE && active < count) drawGuides(canvas, here, block)
        val dot = Globals.Space.ANCHOR_DOT * d / 2f
        val sigma = SWELL_REACH * d
        val farthest = hypot(box.width(), box.height()).coerceAtLeast(1f)
        val g = glide.value
        for (i in 0 until count) {
            val px = fromX[i] + (x[i] - fromX[i]) * g
            val py = fromY[i] + (y[i] - fromY[i]) * g
            val away = hypot(px - focusX, py - focusY)
            val p = (here * (1f + RIPPLE) - RIPPLE * away / farthest).coerceIn(0f, 1f)
            if (p <= 0f) continue
            val s = away / sigma
            // The dot under a held block's centre would sit on its text: the hairlines crossing there say enough.
            val held = if (i == active) guides.value.coerceIn(0f, 1f) else 0f
            val near = exp(-s * s) * swell.value.coerceIn(0f, 1f) * (1f - held)
            val r = dot * p * (1f + SWELL * near) * (1f - held)
            val alpha = REST_ALPHA + (NEAR_ALPHA - REST_ALPHA) * near
            val paint = if (open[i]) fill else line
            paint.alpha = (alpha * p * OPAQUE).toInt()
            canvas.drawCircle(px, py, r, paint)
        }
    }

    /** Hairlines across and down through the dot that holds the block, and the ring it pulses with as it takes hold. */
    private fun drawGuides(canvas: Canvas, here: Float, block: RectF?) {
        val a = guides.value.coerceIn(0f, 1f) * here
        if (a <= 0f) return
        val gx = x[active]
        val gy = y[active]
        line.alpha = (a * GUIDE_ALPHA * OPAQUE).toInt()
        canvas.drawLine(gx, box.top, gx, block?.top ?: gy, line)
        canvas.drawLine(gx, block?.bottom ?: gy, gx, box.bottom, line)
        canvas.drawLine(box.left, gy, block?.left ?: gx, gy, line)
        canvas.drawLine(block?.right ?: gx, gy, box.right, gy, line)
        val p = pulse.value.coerceIn(0f, 1f)
        if (p <= 0f) return
        line.alpha = (p * here * OPAQUE).toInt()
        canvas.drawCircle(gx, gy, PULSE_REACH * d * (1f - p), line)
    }

    private fun take(points: Array<PointF>, n: Int) {
        count = n
        for (i in 0 until n) {
            x[i] = points[i].x
            y[i] = points[i].y
        }
    }

    /** Dots that merged are one now. */
    private fun merged() {
        if (nextCount == 0) return
        count = nextCount
        nextCount = 0
        for (i in 0 until count) {
            x[i] = nextX[i]
            y[i] = nextY[i]
        }
        glide.snapTo(1f)
    }

    private fun nearest(px: Float, py: Float, xs: FloatArray, ys: FloatArray, n: Int): Int {
        var best = 0
        var least = Float.MAX_VALUE
        for (i in 0 until n) {
            val away = hypot(xs[i] - px, ys[i] - py)
            if (away < least) {
                least = away
                best = i
            }
        }
        return best
    }

    companion object {
        const val NONE = -1

        /** The densest grid's points, plus the moved block's own spot when that is off the grid, where it stands if it had stepped aside, and the dock. */
        const val MOST = Grid.MOST + 3

        private const val PRECISION = 0.002f
        private const val OPAQUE = 255
        private const val REST_ALPHA = 0.32f
        private const val NEAR_ALPHA = 0.9f
        private const val GUIDE_ALPHA = 0.35f

        /** How much later the farthest dot arrives than the nearest, as a share of the whole ripple. */
        private const val RIPPLE = 0.7f

        /** A dot right under the finger grows by this share; the effect fades out over [SWELL_REACH] dp. */
        private const val SWELL = 0.9f
        private const val SWELL_REACH = 84f

        /** How far the pulse of the dot that takes hold rings out (dp). */
        private const val PULSE_REACH = 26f
    }
}
