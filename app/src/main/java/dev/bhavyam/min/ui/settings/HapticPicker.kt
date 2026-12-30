package dev.bhavyam.min.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.HapticProfile
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Tactile haptic picker on the Motion settings page: five profile names in a row under a
 * spring-gliding highlight (each plays its own feel as reached), over a fine-mark playground strip
 * where sliding raises a wave with [Haptic.Step] (and [Haptic.End] at the edges), tapping plays
 * [Haptic.Do], and holding lifts ([Haptic.Lift]) and lands ([Haptic.Land]) on release.
 */
@SuppressLint("ViewConstructor")
class HapticPicker(
    context: Context,
    private val settings: SettingsStore,
    private val onPick: (Int) -> Unit,
) : View(context), Themed {

    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val names = Array(HapticProfile.entries.size) { HapticProfile.entries[it].name }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val metrics = Paint.FontMetrics()
    private val rect = RectF()

    private var radius = 0f
    private var trackColor = 0
    private var pillColor = 0
    private var mutedColor = 0
    private var inkColor = 0
    private var markIdleColor = 0
    private var markLitColor = 0
    private var markHoldColor = 0

    /** Stored setting value (0 = Off, 1..5 = [HapticProfile]). */
    private var current = 1

    /** Highlight column (0 .. 4) and visibility (1 when on, 0 when off). */
    private val profileAt = Spring(PRECISION) { invalidate() }
    private val profileLit = Spring(PRECISION) { invalidate() }

    /** Playground state: finger position (0 .. 1), active wave, hold swell, tap/land pulse, edge stretch (px). */
    private val finger = Spring(PRECISION) { invalidate() }
    private val wave = Spring(PRECISION) { invalidate() }
    private val hold = Spring(PRECISION) { invalidate() }
    private val pulse = Spring(PRECISION) { invalidate() }
    private val edge = Spring(EDGE_PRECISION) { invalidate() }

    private var zone = ZONE_NONE
    private var downX = 0f
    private var downY = 0f
    private var sliding = false
    private var held = false
    private var lastProfileCol = -1
    private var lastMark = -1
    private var endSign = 0

    private val holdTrigger = Runnable {
        if (zone == ZONE_PLAY && !sliding) {
            held = true
            parent?.requestDisallowInterceptTouchEvent(true)
            val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
            wave.animateTo(1f, spec)
            hold.animateTo(1f, spec)
            feel(Haptic.Lift)
        }
    }

    init {
        contentDescription = "Haptic profile picker and tactile playground"
        finger.snapTo(0.5f)
    }

    /** Syncs the picker to [value] (0 = Off, 1..5 = profile) without interrupting an active drag. */
    fun sync(value: Int, animate: Boolean) {
        val clamped = value.coerceIn(0, names.size)
        if (clamped == current && (profileAt.isRunning || profileLit.isRunning)) return
        current = clamped
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        val litTarget = if (clamped > 0) 1f else 0f
        if (clamped > 0) {
            val col = (clamped - 1).toFloat()
            if (animate) profileAt.animateTo(col, spec) else profileAt.snapTo(col)
        }
        if (animate) profileLit.animateTo(litTarget, spec) else profileLit.snapTo(litTarget)
        invalidate()
    }

    override fun applyTheme(theme: Theme) {
        trackColor = theme.pressed
        pillColor = theme.primary.soft
        mutedColor = theme.muted
        inkColor = theme.primary.ink
        markIdleColor = Theme.withAlpha(theme.text, MARK_IDLE_ALPHA)
        markLitColor = theme.primary.color
        markHoldColor = theme.text
        radius = theme.radiusInner
        labelPaint.typeface = theme.regular
        labelPaint.textSize = theme.em(Globals.Type.CHIP)
        markPaint.strokeWidth = MARK_STROKE * d
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = ((ROW_HEIGHT + STRIP_GAP + PLAY_HEIGHT) * d).roundToInt()
        setMeasuredDimension(w, h)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(holdTrigger)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        if (w <= 0f) return
        val rowH = ROW_HEIGHT * d
        val gap = STRIP_GAP * d
        val playTop = rowH + gap
        val playH = PLAY_HEIGHT * d
        val lit = profileLit.value.coerceIn(0f, 1f)

        // Top strip: five profile names with a spring-gliding highlight.
        rect.set(0f, 0f, w, rowH)
        val rowR = min(radius, rowH / 2f)
        trackPaint.color = trackColor
        canvas.drawRoundRect(rect, rowR, rowR, trackPaint)

        val inset = PILL_INSET * d
        val colW = (w - 2f * inset) / names.size
        if (lit > 0.001f) {
            val minLeft = inset * 0.35f
            val maxLeft = w - inset * 0.35f - colW
            val pillLeft = (inset + profileAt.value * colW).coerceIn(minLeft, maxLeft)
            rect.set(pillLeft, inset, pillLeft + colW, rowH - inset)
            val pillR = min((rowR - inset).coerceAtLeast(0f), rect.height() / 2f)
            pillPaint.color = Theme.withAlpha(pillColor, (Color.alpha(pillColor) / 255f) * lit)
            canvas.drawRoundRect(rect, pillR, pillR, pillPaint)
        }

        labelPaint.getFontMetrics(metrics)
        val baseline = rowH / 2f - (metrics.ascent + metrics.descent) / 2f
        val pos = profileAt.value
        for (i in names.indices) {
            val proximity = (1f - abs(pos - i)).coerceIn(0f, 1f) * lit
            labelPaint.color = Theme.mix(mutedColor, inkColor, proximity)
            val cx = inset + (i + 0.5f) * colW
            val tw = labelPaint.measureText(names[i])
            canvas.drawText(names[i], cx - tw / 2f, baseline, labelPaint)
        }

        // Bottom strip: fine-mark tactile playground.
        val dim = Globals.Alpha.DISABLED + (1f - Globals.Alpha.DISABLED) * lit
        rect.set(0f, playTop, w, playTop + playH)
        val playR = min(radius, playH / 2f)
        trackPaint.color = Theme.withAlpha(trackColor, (Color.alpha(trackColor) / 255f) * dim)
        canvas.drawRoundRect(rect, playR, playR, trackPaint)

        val padX = PLAY_INSET * d
        val span = (w - 2f * padX).coerceAtLeast(1f)
        val step = span / (MARKS - 1)
        val centerY = playTop + playH / 2f
        val idleHalf = MARK_IDLE_H * d / 2f
        val peakHalf = MARK_PEAK_H * d / 2f
        val holdAmount = hold.value.coerceIn(0f, 1f)
        val waveAmount = wave.value.coerceIn(0f, 1f)
        val pulseAmount = pulse.value.coerceIn(0f, 1f)
        val fingerMark = finger.value.coerceIn(0f, 1f) * (MARKS - 1)
        val sigma = WAVE_SIGMA + HOLD_SIGMA_ADD * holdAmount
        val invTwoSigmaSq = 1f / (2f * sigma * sigma)
        val shift = edge.value

        for (i in 0 until MARKS) {
            val dist = i - fingerMark
            val bell = exp(-(dist * dist) * invTwoSigmaSq)
            val lift = (waveAmount * bell + pulseAmount * bell * PULSE_BOOST).coerceIn(0f, 1.15f)
            val halfH = idleHalf + (peakHalf - idleHalf) * lift
            val x = padX + i * step + shift * (0.35f + 0.65f * bell)
            val baseColor = Theme.mix(markIdleColor, markLitColor, (lift * 0.85f).coerceIn(0f, 1f))
            val color = if (holdAmount > 0.001f) {
                Theme.mix(baseColor, markHoldColor, (holdAmount * bell * 0.5f).coerceIn(0f, 1f))
            } else {
                baseColor
            }
            markPaint.color = Theme.withAlpha(color, (Color.alpha(color) / 255f) * dim)
            canvas.drawLine(x, centerY - halfH, x, centerY + halfH, markPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val rowH = ROW_HEIGHT * d
        val playTop = rowH + STRIP_GAP * d
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                sliding = false
                held = false
                endSign = 0
                lastMark = -1
                zone = when {
                    e.y <= rowH + STRIP_GAP * d * 0.5f -> ZONE_PROFILES
                    e.y >= playTop - STRIP_GAP * d * 0.5f -> ZONE_PLAY
                    else -> ZONE_NONE
                }
                if (zone == ZONE_PROFILES) {
                    lastProfileCol = colAt(e.x)
                    return true
                }
                if (zone == ZONE_PLAY) {
                    val norm = normPlayX(e.x)
                    finger.snapTo(norm)
                    lastMark = markAt(norm)
                    postDelayed(holdTrigger, Globals.Motion.LIFT_DELAY)
                    return true
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                val dy = e.y - downY
                if (zone == ZONE_PROFILES) {
                    if (!sliding) {
                        if (abs(dx) > slop && abs(dx) >= abs(dy)) {
                            sliding = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                            selectProfile(colAt(e.x), replayIfSame = false)
                        } else if (abs(dy) > slop) {
                            zone = ZONE_NONE
                            return false
                        }
                    } else {
                        val col = colAt(e.x)
                        if (col != lastProfileCol) selectProfile(col, replayIfSame = false)
                    }
                    return true
                }
                if (zone == ZONE_PLAY) {
                    if (!sliding && !held) {
                        if (abs(dx) > slop && abs(dx) >= abs(dy)) {
                            removeCallbacks(holdTrigger)
                            sliding = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                            wave.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                        } else if (abs(dy) > slop) {
                            removeCallbacks(holdTrigger)
                            zone = ZONE_NONE
                            return false
                        }
                    }
                    if (sliding || held) movePlayground(e.x)
                    return true
                }
                return false
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(holdTrigger)
                val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
                if (zone == ZONE_PROFILES) {
                    if (!sliding) selectProfile(colAt(e.x), replayIfSame = true)
                } else if (zone == ZONE_PLAY) {
                    if (held) {
                        feel(Haptic.Land)
                        pulse.snapTo(0.85f)
                        pulse.animateTo(0f, spec)
                    } else if (!sliding) {
                        val norm = normPlayX(e.x)
                        finger.snapTo(norm)
                        feel(Haptic.Do)
                        pulse.snapTo(1f)
                        pulse.animateTo(0f, spec)
                    }
                    wave.animateTo(0f, spec)
                    hold.animateTo(0f, spec)
                    edge.animateTo(0f, spec)
                }
                zone = ZONE_NONE
                sliding = false
                held = false
                endSign = 0
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(holdTrigger)
                val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
                wave.animateTo(0f, spec)
                hold.animateTo(0f, spec)
                edge.animateTo(0f, spec)
                zone = ZONE_NONE
                sliding = false
                held = false
                endSign = 0
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private fun colAt(x: Float): Int {
        val inset = PILL_INSET * d
        val span = (width - 2f * inset).coerceAtLeast(1f)
        return (((x - inset) / span) * names.size).toInt().coerceIn(0, names.lastIndex)
    }

    private fun selectProfile(col: Int, replayIfSame: Boolean) {
        lastProfileCol = col
        val targetValue = col + 1
        val changed = current != targetValue
        current = targetValue
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        profileAt.animateTo(col.toFloat(), spec)
        profileLit.animateTo(1f, spec)
        if (changed) {
            onPick(targetValue)
            feel(Haptic.On)
        } else if (replayIfSame) {
            feel(Haptic.Do)
        }
    }

    private fun normPlayX(x: Float): Float {
        val padX = PLAY_INSET * d
        val span = (width - 2f * padX).coerceAtLeast(1f)
        return ((x - padX) / span).coerceIn(0f, 1f)
    }

    private fun markAt(norm: Float): Int = (norm * (MARKS - 1)).roundToInt().coerceIn(0, MARKS - 1)

    private fun movePlayground(x: Float) {
        val padX = PLAY_INSET * d
        val rightEdge = width - padX
        val norm = normPlayX(x)
        finger.snapTo(norm)

        val overshoot = when {
            x < padX -> x - padX
            x > rightEdge -> x - rightEdge
            else -> 0f
        }
        edge.snapTo(rubberBand(overshoot, EDGE_EXTENT * d, Globals.Motion.RUBBER_BAND))

        val mark = markAt(norm)
        if (mark != lastMark) {
            lastMark = mark
            if (mark == 0 || mark == MARKS - 1) {
                val sign = if (mark == 0) -1 else 1
                if (endSign != sign) {
                    endSign = sign
                    feel(Haptic.End)
                    pulse.snapTo(0.75f)
                    pulse.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                }
            } else {
                endSign = 0
                val strength = STEP_MIN_STRENGTH + (1f - STEP_MIN_STRENGTH) * norm
                feel(Haptic.Step, strength)
            }
        }
    }

    private companion object {
        const val ZONE_NONE = 0
        const val ZONE_PROFILES = 1
        const val ZONE_PLAY = 2

        const val ROW_HEIGHT = 42f
        const val PILL_INSET = 3f
        const val STRIP_GAP = 10f
        const val PLAY_HEIGHT = 56f
        const val PLAY_INSET = 16f

        const val MARKS = 25
        const val MARK_STROKE = 2f
        const val MARK_IDLE_H = 12f
        const val MARK_PEAK_H = 34f
        const val MARK_IDLE_ALPHA = 0.28f

        const val WAVE_SIGMA = 2.4f
        const val HOLD_SIGMA_ADD = 1.2f
        const val PULSE_BOOST = 0.45f
        const val EDGE_EXTENT = 10f
        const val STEP_MIN_STRENGTH = 0.45f

        const val PRECISION = 0.001f
        const val EDGE_PRECISION = 0.2f
    }
}
