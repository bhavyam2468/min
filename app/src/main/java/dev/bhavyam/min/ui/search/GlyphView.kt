package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.PressDrawable
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A glyph that says what a tap will do, and — when there is more than one thing it could do — a
 * small wheel of them: drag it down for the next (a phone, then WhatsApp, then a message; a globe,
 * then YouTube, then Maps), let go and it snaps on with a tick. One slide turns it by one, and the
 * wheel has no ends: past the last comes the first again. Only the glyph turning in and the one
 * turning out show while it moves. When the set of glyphs changes, the old one eases down and
 * shrinks as the new one rises cleanly into place.
 *
 * The search bar leads with one (the top hit's ways); the offers on the bar are single glyphs.
 */
@SuppressLint("ViewConstructor")
class GlyphView(context: Context, private val settings: SettingsStore) : View(context) {

    /** A new option was turned to by hand (an index into what [show] was given). */
    var onPick: ((Int) -> Unit)? = null

    /** Each glyph's drawable, made once: switching glyphs allocates nothing after the first time. */
    private val drawables = HashMap<Icons.Icon, IconDrawable>()
    private val options = ArrayList<IconDrawable>()
    private var previous: IconDrawable? = null
    private var color = 0
    private val press = PressDrawable(settings)
    private val morph = Spring(PRECISION) { invalidate() }

    /** Where the wheel is turned to, in options (0 = the first); fractional mid-turn. */
    private val turn = Spring(PRECISION) { invalidate() }

    /** Tactile scale pop on Enter, top-hit lock, or lit offer emphasis (velocity-impulsed to 0). */
    private val popSpring = Spring(PRECISION) { invalidate() }

    /** Subtle inward scale give while pressed (0 idle … 1 pressed). */
    private val pressSpring = Spring(PRECISION) { invalidate() }
    private var wasPressed = false

    private var picked = 0
    private var swapShift = 0f

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downY = 0f
    private var downTurn = 0f
    private var dragging = false
    private var velocity: VelocityTracker? = null
    private val step get() = Globals.Space.ICON * resources.displayMetrics.density * STEP

    init {
        background = press
        morph.snapTo(1f)
        isClickable = true
    }

    /** Brief tactile scale pop (for example when Enter runs or the top hit locks in). */
    fun pop(strength: Float = 1f) {
        popSpring.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION), strength * POP_VELOCITY)
    }

    /** Show one glyph. */
    fun show(glyph: Icons.Icon, animate: Boolean) {
        val one = drawableOf(glyph)
        if (options.size == 1 && options[0] === one) return
        swap(animate) { options += one }
        place(0)
    }

    /**
     * Show the wheel of [glyphs] turned to [pick]. The same glyphs again only turn the wheel; new ones
     * crossfade and rise in (when [animate]).
     */
    fun show(glyphs: List<Icons.Icon>, pick: Int, animate: Boolean) {
        var same = glyphs.size == options.size
        for (i in glyphs.indices) if (same && options[i] !== drawableOf(glyphs[i])) same = false
        if (!same) {
            swap(animate) { for (i in glyphs.indices) options += drawableOf(glyphs[i]) }
            place(pick)
        } else if (pick != picked && !dragging) {
            picked = pick
            // The nearest turn that shows [pick], so the wheel takes the short way round.
            val to = turn.value + wrapped(pick - turn.value)
            if (animate) turn.animateTo(to, settings.spring(SettingsRegistry.CONTROL_MOTION)) else turn.snapTo(to)
        }
    }

    private inline fun swap(animate: Boolean, fill: () -> Unit) {
        previous = options.getOrNull(picked).takeIf { animate }
        options.clear()
        fill()
        for (o in options) o.style(color)
        if (animate) {
            morph.snapTo(0f)
            morph.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        } else {
            morph.snapTo(1f)
        }
    }

    private fun place(pick: Int) {
        picked = pick.coerceIn(0, maxOf(0, options.size - 1))
        turn.snapTo(picked.toFloat())
    }

    fun applyTheme(theme: Theme, ink: Int) {
        color = ink
        for (o in options) o.style(ink)
        previous?.style(ink)
        press.color = theme.pressed
        press.inset = theme.dp(Globals.Space.BAR_BUTTON_INSET)
        press.radius = theme.radiusInside(press.inset)
        swapShift = theme.dp(SWAP_SHIFT_DP)
        invalidate()
    }

    private fun drawableOf(glyph: Icons.Icon) = drawables.getOrPut(glyph) { IconDrawable(glyph) }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val pressedNow = isPressed && !dragging
        if (pressedNow != wasPressed) {
            wasPressed = pressedNow
            pressSpring.animateTo(if (pressedNow) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        }
    }

    // ---------------------------------------------------------------- turning it

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (options.size < 2) return super.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // The wheel turns both ways; search's own push-up mustn't take the gesture.
                parent?.requestDisallowInterceptTouchEvent(true)
                downY = e.y
                downTurn = turn.value
                dragging = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                val dy = e.y - downY
                if (!dragging && abs(dy) > touchSlop) {
                    dragging = true
                    isPressed = false
                    turn.stop()
                }
                if (dragging) {
                    val before = turn.value.roundToInt()
                    turn.snapTo(downTurn + (dy / step).coerceIn(-1f, 1f))
                    if (turn.value.roundToInt() != before) feel(Haptic.Step)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                val tracker = velocity
                tracker?.computeCurrentVelocity(MILLIS_PER_SECOND)
                val v = (tracker?.yVelocity ?: 0f) / step
                // One slide, one option: a flick turns it on, but never further than the next.
                val start = downTurn.roundToInt()
                val crossed = turn.value.roundToInt()
                val target = (turn.value + v * FLING_REACH).roundToInt().coerceIn(start - 1, start + 1)
                turn.animateTo(target.toFloat(), settings.spring(SettingsRegistry.CONTROL_MOTION), v)
                dragging = false
                tracker?.recycle()
                velocity = null
                val option = Math.floorMod(target, options.size)
                if (option != picked) {
                    if (target != crossed) feel(Haptic.Step)
                    picked = option
                    onPick?.invoke(option)
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    /** [d] options, taken the short way round the wheel: into (−n/2, n/2]. */
    private fun wrapped(d: Float): Float {
        val n = options.size.toFloat()
        val m = ((d % n) + n) % n
        return if (m > n / 2f) m - n else m
    }

    // ---------------------------------------------------------------- drawing

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = (Globals.Space.ICON_BUTTON * resources.displayMetrics.density).toInt()
        setMeasuredDimension(resolveSize(size, widthMeasureSpec), resolveSize(size, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val p = morph.value.coerceIn(0f, 1f)
        val extraScale = (1f + popSpring.value.coerceIn(-0.15f, 0.3f) * POP_SCALE) *
            (1f - pressSpring.value.coerceIn(0f, 1f) * PRESS_DIP)
        val newScale = (1f - (1f - p) * SHRINK) * extraScale
        val oldScale = (1f - p * SHRINK) * extraScale
        previous?.let { if (p < 1f) draw(canvas, it, p * swapShift, 1f - p, oldScale) }
        val save = canvas.save()
        canvas.clipRect(0, 0, width, height)
        val t = turn.value
        val arriveShift = (1f - p) * swapShift
        for (i in options.indices) {
            // Option i sits (t − i) steps down, round the wheel: turning it down brings the next in from above.
            val away = wrapped(t - i)
            if (abs(away) < 1f) draw(canvas, options[i], away * step + arriveShift, p * (1f - abs(away)), newScale)
        }
        canvas.restoreToCount(save)
    }

    private fun draw(canvas: Canvas, glyph: IconDrawable, dy: Float, alpha: Float, scale: Float) {
        val s = Globals.Space.ICON * resources.displayMetrics.density * scale
        val l = ((width - s) / 2f).toInt()
        val t = ((height - s) / 2f + dy).toInt()
        glyph.setBounds(l, t, l + s.toInt(), t + s.toInt())
        glyph.alpha = (alpha * Color.alpha(color)).toInt()
        glyph.draw(canvas)
    }

    private companion object {
        const val PRECISION = 0.002f
        /** How much smaller a glyph is as it fades in or out. */
        const val SHRINK = 0.28f
        /** Subtle vertical settle (dp) when a new glyph swaps in. */
        const val SWAP_SHIFT_DP = 4f
        /** Tactile scale pop and press give. */
        const val POP_VELOCITY = 10f
        const val POP_SCALE = 0.42f
        const val PRESS_DIP = 0.10f
        const val MILLIS_PER_SECOND = 1000

        /** Distance between options on the wheel, and the slide that turns it by one, in glyph sizes. */
        const val STEP = 2.2f

        /** Seconds of a fling's speed added to where the wheel lands. */
        const val FLING_REACH = 0.12f
    }
}
