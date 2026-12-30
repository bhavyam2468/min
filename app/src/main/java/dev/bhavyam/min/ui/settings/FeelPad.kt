package dev.bhavyam.min.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.settings.Feel
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Feel pad: one dot on a square, calm ⇄ snappy across, still ⇄ playful up. Drag the dot, or tap
 * a spot; it settles on a 5 × 5 grid with a tick per cell, and on release it springs from the finger to its
 * cell *with the new feel* — the way it moves is the preview.
 *
 * [MomentChips] under it pick whose feel the dot is: everything's, or one moment's. A moment follows
 * everything until its dot is moved, and follows again once dropped back on everything's cell.
 */
@SuppressLint("ViewConstructor")
class FeelPad(context: Context, private val feel: Feel, private val settings: SettingsStore) : View(context), Themed {

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RING_STROKE * resources.displayMetrics.density
    }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val metrics = Paint.FontMetrics()
    private val rect = RectF()
    private var radius = 0f
    private val moments = listOf(feel) + SettingsRegistry.MOMENTS
    private val chips = MomentChips(context, moments, settings)

    /** Which of [moments] the pad edits. */
    private var picked = 0
    private var padHeight = 0

    /** Dot position, 0..1 on each axis (y: 0 still … 1 playful). */
    private var px = settings.pace(feel)
    private var py = settings.bounce(feel)
    private val sx = Spring(PRECISION) { px = it; invalidate() }.also { it.snapTo(px) }
    private val sy = Spring(PRECISION) { py = it; invalidate() }.also { it.snapTo(py) }
    private var cell = cellOf(px, py)

    override fun applyTheme(theme: Theme) {
        fill.color = theme.pressed
        grid.color = Theme.withAlpha(theme.text, GRID_ALPHA)
        dot.color = theme.primary.color
        ring.color = theme.muted
        label.color = theme.muted
        label.typeface = theme.regular
        label.textSize = theme.em(Globals.Type.CHIP)
        radius = theme.radiusInner
        chips.applyTheme(theme)
        requestLayout()
        invalidate()
    }

    /** Re-read the stored feel (adb may have changed it). */
    fun refresh() {
        sx.snapTo(settings.pace(moments[picked]))
        sy.snapTo(settings.bounce(moments[picked]))
        cell = cellOf(px, py)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        padHeight = min(w, (MAX_SIDE * d).toInt())
        val chipsHeight = chips.layout(w.toFloat(), padHeight + CHIPS_GAP * d)
        setMeasuredDimension(w, padHeight + (CHIPS_GAP * d + chipsHeight).toInt())
    }

    private val inset get() = INSET * d
    private fun xOf(v: Float) = inset + v * (width - 2 * inset)
    private fun yOf(v: Float) = padHeight - inset - v * (padHeight - 2 * inset)

    override fun onDraw(canvas: Canvas) {
        rect.set(0f, 0f, width.toFloat(), padHeight.toFloat())
        val r = min(radius, padHeight / 2f)
        canvas.drawRoundRect(rect, r, r, fill)
        for (i in 0 until STEPS) for (j in 0 until STEPS) {
            canvas.drawCircle(xOf(i / (STEPS - 1f)), yOf(j / (STEPS - 1f)), GRID_DOT * d, grid)
        }
        label.getFontMetrics(metrics)
        val pad = LABEL_PAD * d
        canvas.drawText(CALM, pad, padHeight - pad - metrics.descent, label)
        canvas.drawText(SNAPPY, width - pad - label.measureText(SNAPPY), padHeight - pad - metrics.descent, label)
        canvas.drawText(PLAYFUL, (width - label.measureText(PLAYFUL)) / 2f, pad - metrics.ascent, label)
        if (picked != 0) canvas.drawCircle(xOf(settings.pace(feel)), yOf(settings.bounce(feel)), RING * d, ring)
        canvas.drawCircle(xOf(px), yOf(py), DOT * d, dot)
        chips.draw(canvas, picked)
    }

    private var grabbed = false
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    /**
     * Grab the dot and drag it; tap anywhere to send it there. A drag that starts away from the dot
     * is left to the page, so the settings still scroll over the pad.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = ((e.x - inset) / (width - 2 * inset)).coerceIn(0f, 1f)
        val y = ((padHeight - inset - e.y) / (padHeight - 2 * inset)).coerceIn(0f, 1f)
        if (e.actionMasked != MotionEvent.ACTION_DOWN && downY >= padHeight) {
            if (e.actionMasked == MotionEvent.ACTION_UP && hypot(e.x - downX, e.y - downY) < slop) pick(chips.at(e.x, e.y))
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                grabbed = e.y < padHeight && hypot(e.x - xOf(px), e.y - yOf(py)) < GRAB * d
                if (grabbed) parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (!grabbed) return true
            MotionEvent.ACTION_UP -> {
                if (grabbed || hypot(e.x - downX, e.y - downY) < slop) settle(x, y, dragged = grabbed)
                grabbed = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (grabbed) settle(px, py, dragged = true)
                grabbed = false
                return true
            }
        }
        sx.snapTo(x)
        sy.snapTo(y)
        val c = cellOf(x, y)
        if (c != cell) {
            cell = c
            feel(Haptic.Step)
        }
        return true
    }

    /** Edit the moment at [index] (none if negative): the dot glides to its place. */
    private fun pick(index: Int) {
        if (index < 0 || index == picked) return
        picked = index
        val pace = settings.pace(moments[index])
        val bounce = settings.bounce(moments[index])
        cell = cellOf(pace, bounce)
        glide(pace, bounce, settings.spring(SettingsRegistry.MOVE_MOTION))
        feel(Haptic.Step)
        invalidate()
    }

    private fun glide(pace: Float, bounce: Float, spec: SpringSpec) {
        sx.animateTo(pace, spec)
        sy.animateTo(bounce, spec)
    }

    /** Snap to the cell, store it (or follow everything again), and travel there with the feel just chosen. */
    private fun settle(x: Float, y: Float, dragged: Boolean) {
        val pace = snap(x)
        val bounce = snap(y)
        val moment = moments[picked]
        val everything = moment.follows
        if (everything != null && cellOf(pace, bounce) == cellOf(settings.pace(everything), settings.bounce(everything))) {
            settings.follow(moment)
        } else {
            settings.setFeel(moment, pace, bounce)
        }
        glide(pace, bounce, settings.spring(SettingsRegistry.MOVE_MOTION, pace, bounce))
        feel(if (dragged) Haptic.Land else Haptic.Do)
    }

    private fun snap(v: Float) = (v * (STEPS - 1)).roundToInt() / (STEPS - 1f)
    private fun cellOf(x: Float, y: Float) = (x * (STEPS - 1)).roundToInt() * STEPS + (y * (STEPS - 1)).roundToInt()

    private companion object {
        const val STEPS = 5
        const val MAX_SIDE = 280f
        const val INSET = 40f
        /** How close (dp) to the dot a touch must land to pick it up. */
        const val GRAB = 36f
        const val DOT = 10f
        const val RING = 12f
        const val RING_STROKE = 1.5f
        const val CHIPS_GAP = 8f
        const val GRID_DOT = 2f
        const val GRID_ALPHA = 0.25f
        const val LABEL_PAD = 10f
        const val PRECISION = 0.0005f
        const val CALM = "calm"
        const val SNAPPY = "snappy"
        const val PLAYFUL = "playful"
    }
}
