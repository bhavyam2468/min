package dev.bhavyam.min.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import kotlin.math.abs

/**
 * A switch whose thumb and colours ride one spring, its track and thumb cornered like every other
 * surface. Touching the switch or its row widens the thumb toward its target; dragging slides it
 * 1:1 with the finger and flicking or tapping commits with [Haptic.On] / [Haptic.Off] as it lands.
 */
@SuppressLint("ViewConstructor")
class SwitchView(context: Context, private val settings: SettingsStore) : View(context), Themed {

    /** Optional direct listener when the switch is toggled by sliding or tapping it directly. */
    var onToggle: ((Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var offTrack = 0
    private var onTrack = 0
    private var offThumb = 0
    private var onThumb = 0
    private var position = 0f
    private var pressLevel = 0f
    private var radius = 0f

    private var pendingHaptic: Haptic? = null
    private var pendingVelocity = 0f
    private var dragging = false
    private var activeTouch = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastTime = 0L
    private var dragStartPos = 0f
    private var smoothedVx = 0f

    private val spring = Spring(PRECISION) { p ->
        position = p
        val h = pendingHaptic
        if (h != null && isNearTarget(p, springTarget)) {
            pendingHaptic = null
            feel(h)
        }
        invalidate()
    }.also {
        it.onRest = {
            val h = pendingHaptic
            if (h != null) {
                pendingHaptic = null
                feel(h)
            }
        }
    }

    private var springTarget = 0f

    /** 0 at rest … 1 while pressed: widens the thumb toward its target. */
    private val pressSpring = Spring(PRECISION) { pressLevel = it; invalidate() }

    var isChecked = false
        private set

    fun setChecked(checked: Boolean, animate: Boolean) {
        val changed = checked != isChecked
        isChecked = checked
        val target = if (checked) 1f else 0f
        springTarget = target
        val releaseVel = pendingVelocity
        pendingVelocity = 0f
        if (animate) {
            if (changed) {
                val h = if (checked) Haptic.On else Haptic.Off
                if (isNearTarget(position, target)) {
                    pendingHaptic = null
                    feel(h)
                } else {
                    pendingHaptic = h
                }
            }
            val startVel = if (releaseVel != 0f) releaseVel else spring.velocity
            spring.animateTo(target, spec(), startVelocity = startVel)
        } else {
            pendingHaptic = null
            spring.snapTo(target)
        }
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        if (!activeTouch) pressSpring.animateTo(if (pressed) 1f else 0f, spec())
    }

    override fun jumpDrawablesToCurrentState() {
        super.jumpDrawablesToCurrentState()
        if (!activeTouch) pressSpring.snapTo(if (isPressed) 1f else 0f)
    }

    private fun spec() = settings.spring(SettingsRegistry.CONTROL_MOTION)

    private fun thumbTravel(): Float {
        val h = height.toFloat()
        val inset = Globals.Space.SWITCH_INSET * resources.displayMetrics.density
        val size = h - 2f * inset
        return (width - 2f * inset - size).coerceAtLeast(1f)
    }

    private fun commitToggle(next: Boolean, releaseVelocity: Float) {
        pendingVelocity = releaseVelocity
        val callback = onToggle
        if (callback != null) {
            callback(next)
        } else {
            val clicked = (parent as? View)?.performClick() ?: false
            if (!clicked || isChecked != next) setChecked(next, animate = true)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activeTouch = true
                dragging = false
                downX = e.x
                downY = e.y
                lastX = e.x
                lastTime = e.eventTime
                dragStartPos = position
                smoothedVx = 0f
                pendingHaptic = null
                pressSpring.animateTo(1f, spec())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dt = (e.eventTime - lastTime).coerceAtLeast(1L)
                val dx = e.x - lastX
                lastX = e.x
                lastTime = e.eventTime
                smoothedVx = smoothedVx * SPEED_KEEP + (dx / dt) * (1f - SPEED_KEEP)
                if (!dragging && abs(e.x - downX) > touchSlop) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    val pos = (dragStartPos + (e.x - downX) / thumbTravel()).coerceIn(0f, 1f)
                    spring.snapTo(pos)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                activeTouch = false
                pressSpring.animateTo(0f, spec())
                if (dragging) {
                    dragging = false
                    val posVel = (smoothedVx * 1000f) / thumbTravel()
                    val next = resolveSlideTarget(position, posVel, isChecked)
                    if (next != isChecked) {
                        commitToggle(next, posVel)
                    } else {
                        springTarget = if (isChecked) 1f else 0f
                        spring.animateTo(springTarget, spec(), startVelocity = posVel)
                    }
                } else {
                    val inside = e.x >= -touchSlop && e.x <= width + touchSlop &&
                        e.y >= -touchSlop && e.y <= height + touchSlop
                    if (inside) commitToggle(!isChecked, 0f)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                activeTouch = false
                pressSpring.animateTo(0f, spec())
                if (dragging) {
                    dragging = false
                    springTarget = if (isChecked) 1f else 0f
                    spring.animateTo(springTarget, spec())
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun applyTheme(theme: Theme) {
        offTrack = theme.border
        onTrack = theme.primary.color
        offThumb = theme.text
        onThumb = theme.primary.on
        radius = theme.radiusOf(theme.dp(Globals.Space.SWITCH_HEIGHT))
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension((Globals.Space.SWITCH_WIDTH * d).toInt(), (Globals.Space.SWITCH_HEIGHT * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val t = position.coerceIn(0f, 1f)
        val h = height.toFloat()
        val w = width.toFloat()
        rect.set(0f, 0f, w, h)
        paint.color = Theme.mix(offTrack, onTrack, t)
        canvas.drawRoundRect(rect, radius, radius, paint)

        val inset = Globals.Space.SWITCH_INSET * resources.displayMetrics.density
        val size = h - 2f * inset
        val stretch = thumbStretch(pressLevel, if (dragging) 0f else spring.velocity)
        val thumbW = size * (1f + stretch)
        val thumbH = size * (1f - stretch * VOLUME_SQUASH)
        val travel = (w - 2f * inset - thumbW).coerceAtLeast(0f)
        // Anchored to the active side so pressing widens the thumb inward toward its target.
        val lean = if (dragging) 0f else (if (isChecked) -1f else 1f) * pressLevel.coerceIn(0f, 1f) * size * PRESS_LEAN
        val left = inset + travel * position + lean
        val top = (h - thumbH) / 2f
        rect.set(left, top, left + thumbW, top + thumbH)
        paint.color = Theme.mix(offThumb, onThumb, t)
        val inner = minOf(maxOf(radius - inset, 0f), thumbH / 2f)
        canvas.drawRoundRect(rect, inner, inner, paint)
    }

    companion object {
        private const val PRECISION = 0.002f
        private const val SPEED_KEEP = 0.6f

        /** How much wider the thumb gets when pressed, as a share of its rest size. */
        private const val PRESS_WIDEN = 0.28f

        /** Subtle shift toward the opposite side while pressed, as a share of thumb size. */
        private const val PRESS_LEAN = 0.06f

        /** Maximum flight stretch from spring velocity, and vertical squash to conserve area. */
        private const val MAX_TRAVEL_STRETCH = 0.30f
        private const val VELOCITY_HALF_STRETCH = 10f
        private const val VOLUME_SQUASH = 0.14f

        /** Normalized velocity (tracks/sec) that commits a flick regardless of midpoint. */
        private const val FLICK_VELOCITY = 2.5f

        /** Distance from target at which the landing haptic fires. */
        private const val LAND_EPSILON = 0.14f

        /** Extra width share (0 … ~0.30) combining press widening and spring-flight stretch. */
        internal fun thumbStretch(press: Float, velocity: Float): Float {
            val p = press.coerceIn(0f, 1f) * PRESS_WIDEN
            val v = abs(velocity)
            val travel = if (v > 0f) MAX_TRAVEL_STRETCH * (v / (v + VELOCITY_HALF_STRETCH)) else 0f
            return maxOf(p, travel)
        }

        /** Decides whether a released slide commits to ON or OFF, honouring fast flicks. */
        internal fun resolveSlideTarget(position: Float, velocityTracksPerSec: Float, wasChecked: Boolean): Boolean = when {
            velocityTracksPerSec > FLICK_VELOCITY -> true
            velocityTracksPerSec < -FLICK_VELOCITY -> false
            else -> position >= 0.5f || (position == 0.5f && !wasChecked)
        }

        internal fun isNearTarget(position: Float, target: Float): Boolean = abs(position - target) <= LAND_EPSILON
    }
}
