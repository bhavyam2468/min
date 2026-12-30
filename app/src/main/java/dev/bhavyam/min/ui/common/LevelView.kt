package dev.bhavyam.min.ui.common

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.search.Level
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A result's level (brightness, a volume) as a thick bar under its name, filled with the accent's
 * gradient up to where the level is, a grip riding the fill's end. Touch anywhere on it: the fill
 * glides to the finger, the bar and grip answer the hold, and the phone follows 1:1 between ends
 * while the fill edge leans with finger speed like liquid. Pulling past either end rubber-bands
 * with one [Haptic.End]; steps scale stronger at higher levels.
 */
@SuppressLint("ViewConstructor")
class LevelView(context: Context, private val settings: SettingsStore) : View(context) {

    /** The level was set by hand (redraw the row's detail). */
    var onChange: (() -> Unit)? = null

    /** The phone refused: a permission is missing (the row offers what grants it). */
    var onRefused: (() -> Unit)? = null

    private var level: Level? = null
    private var theme: Theme? = null
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grip = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = RectF()
    private val lit = RectF()
    private val gripBox = RectF()
    private val barPath = Path()
    private val litPath = Path()
    private var radius = 0f
    private var gripWidth = 0f
    private var gripInset = 0f
    private var maxLeanPx = 0f
    private var maxStretchPx = 0f

    /** Where the fill ends, 0..1. */
    private val shown = Spring(PRECISION) { invalidate() }

    /** 0 at rest … 1 while a finger is on the bar: it swells to its full height and the grip answers. */
    private val held = Spring(PRECISION) { invalidate() }

    /** -1 … 1: liquid lean of the fill's leading edge driven by horizontal drag speed. */
    private val lean = Spring(PRECISION) { invalidate() }

    /** Rubber-band stretch (px) when pulling past either end: negative past left, positive past right. */
    private val stretch = Spring(STRETCH_PRECISION) { applyStretch(); invalidate() }

    private var dragging = false
    private var refused = false
    private var lastTouchX = 0f
    private var lastTouchTime = 0L
    private var smoothedSpeed = 0f
    private var hitEnd = 0
    private var lastVirtualStep = -1

    init {
        held.snapTo(0f)
        lean.snapTo(0f)
        stretch.snapTo(0f)
    }

    fun bind(level: Level?) {
        this.level = level
        visibility = if (level == null) GONE else VISIBLE
        if (level == null || dragging) return
        val target = level.value.coerceIn(0f, 1f)
        if (shown.value != target) shown.animateTo(target, spec())
    }

    /** Clears transient touch springs cleanly when a host row is recycled. */
    fun resetTouch() {
        dragging = false
        refused = false
        hitEnd = 0
        smoothedSpeed = 0f
        held.snapTo(0f)
        lean.snapTo(0f)
        stretch.snapTo(0f)
    }

    /** [radius]: the bar's corner, parallel to whatever holds it. */
    fun applyTheme(theme: Theme, radius: Float) {
        this.theme = theme
        this.radius = radius
        track.color = Theme.withAlpha(theme.text, Globals.Alpha.PRESSED)
        grip.color = theme.primary.on
        minimumHeight = theme.dp(Globals.Space.LEVEL_HEIGHT).toInt()
        gripWidth = theme.dp(Globals.Space.LEVEL_GRIP)
        gripInset = theme.dp(Globals.Space.LEVEL_GRIP_INSET)
        maxLeanPx = theme.dp(MAX_LEAN_DP)
        maxStretchPx = theme.dp(MAX_STRETCH_DP)
        shade()
        invalidate()
    }

    /** As wide as it is given (at least its minimum), exactly its own height: never the height of whatever holds it. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(minimumHeight, heightMeasureSpec),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        shade()
        applyStretch()
    }

    /** The fill's gradient spans the whole bar, so filling more reveals more of it rather than squeezing it. */
    private fun shade() {
        val t = theme ?: return
        if (width == 0) return
        fill.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, t.primary.gradientStart, t.primary.gradientEnd, Shader.TileMode.CLAMP)
    }

    private fun spec() = settings.spring(SettingsRegistry.CONTROL_MOTION)

    private fun applyStretch() {
        val s = stretch.value
        val w = width.toFloat()
        if (w <= 0f || abs(s) < STRETCH_EPSILON) {
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            return
        }
        val ratio = abs(s) / w
        pivotX = if (s > 0f) 0f else w
        pivotY = height / 2f
        scaleX = 1f + ratio
        scaleY = 1f - ratio * OVERSCROLL_SQUASH
        translationX = s * OVERSCROLL_SHIFT
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val level = level ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                dragging = true
                refused = false
                hitEnd = 0
                smoothedSpeed = 0f
                lastTouchX = e.x
                lastTouchTime = e.eventTime
                lastVirtualStep = virtualStep(level.value)
                held.animateTo(1f, spec())
                stretch.animateTo(0f, spec())
                lean.animateTo(0f, spec())
                follow(level, e.x, glide = true)
            }
            MotionEvent.ACTION_MOVE -> if (dragging && !refused) {
                val dt = (e.eventTime - lastTouchTime).coerceAtLeast(1L)
                val dx = e.x - lastTouchX
                lastTouchX = e.x
                lastTouchTime = e.eventTime
                smoothedSpeed = smoothedSpeed * SPEED_KEEP + (dx / dt) * (1f - SPEED_KEEP)

                val overshoot = overshootOf(e.x, width.toFloat())
                if (overshoot != 0f) {
                    stretch.snapTo(rubberBand(overshoot, maxStretchPx, Globals.Motion.RUBBER_BAND))
                    lean.animateTo(0f, spec())
                } else {
                    if (stretch.value != 0f || stretch.isRunning) stretch.snapTo(0f)
                    lean.animateTo(leanForSpeed(smoothedSpeed, width.toFloat()), spec())
                }
                follow(level, e.x, glide = false)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                smoothedSpeed = 0f
                held.animateTo(0f, spec())
                lean.animateTo(0f, spec())
                stretch.animateTo(0f, spec())
                if (refused) onRefused?.invoke()
            }
        }
        return true
    }

    private fun follow(level: Level, x: Float, glide: Boolean) {
        val w = width.toFloat()
        val raw = if (w > 0f) x / w else 0f
        var v = raw.coerceIn(0f, 1f)
        val steps = level.steps
        if (steps > 0) v = (v * steps).roundToInt() / steps.toFloat()

        val endSide = when {
            raw <= 0f || v <= 0f -> -1
            raw >= 1f || v >= 1f -> 1
            else -> 0
        }
        var firedEnd = false
        if (endSide != 0 && endSide != hitEnd && !glide) {
            feel(Haptic.End)
            hitEnd = endSide
            firedEnd = true
        } else if (endSide == 0 && raw > END_HYSTERESIS && raw < 1f - END_HYSTERESIS) {
            hitEnd = 0
        }

        if (v == shown.target) return
        if (!level.set(v)) {
            refused = true
            return
        }
        if (!firedEnd) {
            if (steps > 0) {
                feel(Haptic.Step, stepStrength(v))
            } else {
                val vs = virtualStep(v)
                if (vs != lastVirtualStep) {
                    lastVirtualStep = vs
                    feel(Haptic.Step, stepStrength(v) * CONTINUOUS_STEP_SCALE)
                }
            }
        }
        if (glide) shown.animateTo(v, spec()) else shown.snapTo(v)
        onChange?.invoke()
    }

    override fun onDraw(canvas: Canvas) {
        val h = height * (REST_THICKNESS + (1f - REST_THICKNESS) * held.value)
        val top = (height - h) / 2f
        bar.set(0f, top, width.toFloat(), top + h)
        val r = minOf(radius, h / 2f)
        // The fill never shrinks below a rounded nub, so the grip always has somewhere to sit.
        val value = shown.value.coerceIn(0f, 1f)
        val end = (width * value).coerceAtLeast(h)
        canvas.drawRoundRect(bar, r, r, track)

        val leanPx = liquidLeanPx(lean.value, value, maxLeanPx)
        if (abs(leanPx) < LEAN_EPSILON) {
            lit.set(0f, top, end, top + h)
            canvas.drawRoundRect(lit, r, r, fill)
        } else {
            barPath.rewind()
            barPath.addRoundRect(bar, r, r, Path.Direction.CW)
            val trailX = (end - r - leanPx * EDGE_TRAIL).coerceAtLeast(0f)
            val cornerX = (end - leanPx * EDGE_TRAIL).coerceIn(trailX, width.toFloat())
            val noseX = (end + leanPx).coerceIn(r, width.toFloat())
            val midY = top + h * 0.5f
            litPath.rewind()
            litPath.moveTo(0f, top)
            litPath.lineTo(trailX, top)
            litPath.cubicTo(cornerX, top, noseX, top + h * CAP_CONTROL_Y, noseX, midY)
            litPath.cubicTo(noseX, top + h * (1f - CAP_CONTROL_Y), cornerX, top + h, trailX, top + h)
            litPath.lineTo(0f, top + h)
            litPath.close()
            val save = canvas.save()
            canvas.clipPath(barPath)
            canvas.drawPath(litPath, fill)
            canvas.restoreToCount(save)
        }

        val hFrac = held.value.coerceIn(0f, 1f)
        val gw = gripWidth * (1f + GRIP_HOLD_WIDTH * hFrac)
        val gh = h * (GRIP_SHARE + GRIP_HOLD_HEIGHT * hFrac)
        val gx = (end - gripInset - gw / 2f + leanPx * GRIP_LEAN_SHARE).coerceIn(gw, width - gripInset)
        grip.alpha = ((GRIP_REST_ALPHA + (1f - GRIP_REST_ALPHA) * hFrac) * OPAQUE).toInt()
        gripBox.set(gx - gw / 2f, top + (h - gh) / 2f, gx + gw / 2f, top + (h + gh) / 2f)
        canvas.drawRoundRect(gripBox, gw / 2f, gw / 2f, grip)
    }

    companion object {
        private const val PRECISION = 0.001f
        private const val STRETCH_PRECISION = 0.05f
        private const val OPAQUE = 255

        /** The bar's height at rest, as a share of its height while held. */
        private const val REST_THICKNESS = 0.82f

        /** The grip's height at rest, and how much taller/wider it grows when held. */
        private const val GRIP_SHARE = 0.42f
        private const val GRIP_HOLD_HEIGHT = 0.14f
        private const val GRIP_HOLD_WIDTH = 0.28f
        private const val GRIP_REST_ALPHA = 0.78f
        private const val GRIP_LEAN_SHARE = 0.35f

        /** Liquid meniscus lean: maximum bulge (dp), corner trail ratio, and speed normalization. */
        private const val MAX_LEAN_DP = 10f
        private const val LEAN_EPSILON = 0.15f
        private const val EDGE_TRAIL = 0.35f
        private const val CAP_CONTROL_Y = 0.22f
        private const val SPEED_KEEP = 0.65f
        private const val LEAN_HALF_SPEED = 2.2f

        /** Rubber-band overscroll past either end: max stretch (dp), height squash, and shift share. */
        private const val MAX_STRETCH_DP = 14f
        private const val STRETCH_EPSILON = 0.05f
        private const val OVERSCROLL_SQUASH = 0.45f
        private const val OVERSCROLL_SHIFT = 0.25f

        /** Distance back inside the bar before [Haptic.End] can fire again. */
        private const val END_HYSTERESIS = 0.04f

        /** Step haptic strength floor at 0% (scales up to 1.0 at 100%). */
        private const val MIN_STEP_STRENGTH = 0.30f

        /** Continuous levels (like brightness) tick softly at this many virtual notches. */
        private const val CONTINUOUS_NOTCHES = 16
        private const val CONTINUOUS_STEP_SCALE = 0.72f

        /** Signed distance (px) past [0, width]; 0 when strictly inside the bar. */
        internal fun overshootOf(x: Float, width: Float): Float = when {
            width <= 0f -> 0f
            x < 0f -> x
            x > width -> x - width
            else -> 0f
        }

        /** Maps smoothed horizontal speed (px/ms) into a bounded liquid lean target in [-1, 1]. */
        internal fun leanForSpeed(speedPxPerMs: Float, width: Float): Float {
            if (width <= 0f) return 0f
            // Convert px/ms into bar-widths per second.
            val widthsPerSec = (speedPxPerMs * 1000f) / width
            return widthsPerSec / (abs(widthsPerSec) + LEAN_HALF_SPEED)
        }

        /** Liquid lean bulge (px), tapering smoothly to 0 near either end of the bar. */
        internal fun liquidLeanPx(leanValue: Float, fillValue: Float, maxLeanPx: Float): Float {
            val edgeTaper = (minOf(fillValue, 1f - fillValue) / 0.12f).coerceIn(0f, 1f)
            return leanValue * maxLeanPx * edgeTaper
        }

        /** Scales step haptic strength monotonically from [MIN_STEP_STRENGTH] at 0 to 1 at full level. */
        internal fun stepStrength(levelValue: Float): Float =
            MIN_STEP_STRENGTH + (1f - MIN_STEP_STRENGTH) * levelValue.coerceIn(0f, 1f)

        internal fun virtualStep(levelValue: Float): Int =
            (levelValue.coerceIn(0f, 1f) * CONTINUOUS_NOTCHES).roundToInt()
    }
}
