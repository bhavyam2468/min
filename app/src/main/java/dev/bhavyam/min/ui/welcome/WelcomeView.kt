package dev.bhavyam.min.ui.welcome

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import dev.bhavyam.min.haptics.DialClick
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.home.HomeView
import dev.bhavyam.min.welcome.Template
import dev.bhavyam.min.welcome.Wheel
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * The first time min is opened, and never again. It says its name, the name goes down to the foot of the
 * screen, and a wheel of homes to start from turns in: real ones, small, with the phone's own apps on
 * them. Sliding turns the wheel, a click for every home that passes; thrown hard it spins and stops where
 * it likes. Touching the one in the middle takes it: it grows until it is the screen,
 * and its clock and apps come into focus like a lens being pulled. What is then on screen is home itself.
 */
@SuppressLint("ViewConstructor")
class WelcomeView(
    context: Context,
    private val settings: SettingsStore,
    private val fonts: Fonts,
    private val templates: List<Template>,
    private val host: Host,
) : ViewGroup(context) {

    interface Host {
        /** A home in [template]'s look, and the theme it wears. */
        fun homeOf(template: Template): Pair<HomeView, Theme>

        /** [template] was chosen: home becomes it, out of sight. */
        fun chosen(template: Template)

        /** All of it is over. */
        fun welcomed(template: Template)
    }

    private class Card(val template: Template, val home: HomeView, val theme: Theme)

    private val cards = ArrayList<Card>()
    private val name = NameView(context, settings, fonts)
    private val density = resources.displayMetrics.density

    /** Where the wheel stands, in cards; it may be any number of times round. */
    private val turn: Spring = Spring(PRECISION) {
        tick()
        land()
        place()
    }
    private val dial = DialClick(context)

    /** Thrown, and still going round by itself. */
    private var spinning = false

    /** The wheel comes in: 0 below the screen … 1 there. */
    private val enter = Spring(PRECISION) { place() }

    /** The chosen card: 0 on the wheel … 1 the whole screen. */
    private val open = Spring(PRECISION) { opened() }

    /** Its clock and apps: 1 out of focus … 0 sharp; they only go soft once it is chosen. */
    private val focus = Spring(FOCUS_PRECISION) { p -> chosen?.home?.focus(p) }

    /** The wheel follows the name down, so the two never cross. */
    private val comeIn = Runnable {
        felt = -TURNS_IN.toInt()
        turn.snapTo(-TURNS_IN)
        turn.animateTo(0f, settings.spring(SettingsRegistry.WELCOME_MOTION))
        enter.animateTo(1f, settings.spring(SettingsRegistry.WELCOME_MOTION))
    }

    private var chosen: Card? = null
    private var begun = false
    private var said = false
    private var focusing = false

    /** The homes can be made now: the phone's apps are known. */
    private var ready = false

    private val ground = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.CLEAR }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = fonts.typeface(Fonts.ALL.indexOfFirst { it.name == "Inter" }, LABEL_WEIGHT)
    }

    /** The corner of a card, in the px of the home it shows (which is drawn smaller). */
    private var corner = 0f
    private val rounded = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, corner)
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var downAt = 0f
    private var sliding = false

    /** The finger came down on a wheel that was still turning: lifting it only lets the wheel rest. */
    private var caught = false

    /** The home last heard passing the middle. */
    private var felt = 0

    init {
        isClickable = true // nothing underneath reacts
        setWillNotDraw(false)
        addView(name)
        setOnApplyWindowInsetsListener { _, insets ->
            name.foot = insets.getInsets(WindowInsets.Type.systemBars()).bottom + FOOT_DP * density
            insets
        }
        name.say {
            said = true
            begin()
        }
    }

    /** The phone's apps are known: the homes can be made (one a frame, while the name is still being said). */
    fun ready() {
        if (ready) return
        ready = true
        make(0)
    }

    private fun make(i: Int) {
        val template = templates.getOrNull(i) ?: return begin()
        val (home, theme) = host.homeOf(template)
        home.clipToOutline = true
        home.outlineProvider = rounded
        home.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        home.visibility = INVISIBLE
        cards += Card(template, home, theme)
        addView(home, childCount - 1)
        home.requestApplyInsets()
        postOnAnimation { make(i + 1) }
    }

    /** Once the name has been said and every home is made, the one goes down and the others come up. */
    private fun begin() {
        if (!said || cards.size < templates.size || begun) return
        begun = true
        name.sink()
        postDelayed(comeIn, NAME_AHEAD_MS)
        say()
    }

    // ---------------------------------------------------------------- the wheel

    /** Another home came to the middle: heard and felt. */
    private fun tick() {
        val now = turn.value.roundToInt()
        if (now == felt || !begun) return
        felt = now
        feel(Haptic.Notch)
        dial.click((abs(turn.velocity) / SPIN_FAST).coerceAtMost(1f))
    }

    /** The end of a spin: past its last click it drops into place like a dial, rather than creep there. */
    private fun land() {
        if (!spinning || abs(turn.target - turn.value) > LANDS_WITHIN) return
        spinning = false
        turn.animateTo(turn.target, settings.spring(SettingsRegistry.MOVE_MOTION))
        say()
    }

    override fun onDetachedFromWindow() {
        dial.release()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        for (i in 0 until childCount) getChildAt(i).measure(
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).layout(0, 0, r - l, b - t)
        place()
    }

    /** Puts every card where the wheel has it now. */
    private fun place() {
        if (width == 0) return
        val o = open.value.coerceAtLeast(0f)
        val small = SHARE
        val radius = width * APART / Wheel.x(1f)
        val round = CORNER_DP * density / small * (1f - o.coerceAtMost(1f))
        val reshaped = round != corner
        corner = round
        edge.strokeWidth = density / small
        edge.alpha = (EDGE * (1f - o.coerceIn(0f, 1f)) * OPAQUE).toInt()
        for (i in cards.indices) {
            val home = cards[i].home
            val off = Wheel.offset(i, turn.value, cards.size)
            val mine = cards[i] === chosen
            home.visibility = if (enter.value > 0f && abs(off) < IN_SIGHT) VISIBLE else INVISIBLE
            // On the wheel a home stands still, only the wheel moves: drawn once, then carried about.
            val layer = if (home.visibility == VISIBLE && !mine) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE
            if (home.layerType != layer) home.setLayerType(layer, null)
            if (home.visibility != VISIBLE) continue
            val away = if (mine) 0f else o * AWAY * (if (off < 0f) -1f else 1f)
            val at = off + away
            val scale = if (mine) small + (1f - small) * o else small
            home.scaleX = scale
            home.scaleY = scale
            home.rotation = at * Wheel.STEP * (if (mine) 1f - o else 1f)
            home.translationX = Wheel.x(at) * radius * (if (mine) 1f - o else 1f)
            home.translationY = (height * (CENTRE - HALF) + Wheel.y(at) * radius) * (if (mine) 1f - o else 1f) + (1f - enter.value) * height
            if (reshaped) home.invalidateOutline()
        }
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        super.dispatchDraw(canvas)
        val shown = ((enter.value - LABEL_FROM) / (1f - LABEL_FROM)).coerceIn(0f, 1f) * (1f - open.value.coerceIn(0f, 1f))
        if (shown <= 0f || cards.isEmpty()) return
        // The name of the home in the middle, which fades as another comes by.
        val at = turn.value
        val near = 1f - (2f * abs(at - at.roundToInt())).coerceIn(0f, 1f)
        val y = height * (CENTRE + SHARE / 2f) + LABEL_GAP_DP * density
        label.textSize = LABEL_SP * resources.displayMetrics.scaledDensity()
        label.alpha = (shown * near * OPAQUE).toInt()
        canvas.drawText(cards[Wheel.top(at, cards.size)].template.name, width / 2f, y, label)
    }

    @Suppress("DEPRECATION")
    private fun android.util.DisplayMetrics.scaledDensity() = scaledDensity

    /** A card's ground is drawn under its home: its colour, or a hole in min's window the phone's own wallpaper shows through. */
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val card = cards.firstOrNull { it.home === child } ?: return super.drawChild(canvas, child, drawingTime)
        val w = child.width.toFloat()
        val h = child.height.toFloat()
        var save = canvas.save()
        canvas.concat(child.matrix)
        ground.color = card.theme.bg
        canvas.drawRoundRect(0f, 0f, w, h, corner, corner, if (card.home.showsThrough) hole else ground)
        canvas.restoreToCount(save)
        val more = super.drawChild(canvas, child, drawingTime)
        save = canvas.save()
        canvas.concat(child.matrix)
        canvas.drawRoundRect(0f, 0f, w, h, corner, corner, edge)
        canvas.restoreToCount(save)
        return more
    }

    // ---------------------------------------------------------------- the finger

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (enter.target != 1f || chosen != null) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
                downX = e.x
                // Caught while it turns, it stops under the finger.
                caught = turn.isRunning
                spinning = false
                if (caught) turn.stop()
                downAt = turn.value
                sliding = false
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                if (!sliding && abs(e.x - downX) > touchSlop) {
                    sliding = true
                    downX = e.x
                }
                if (sliding) turn.snapTo(downAt - (e.x - downX) / (width * APART))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tracker = velocity
                tracker?.computeCurrentVelocity(MILLIS_PER_SECOND)
                val speed = -(tracker?.xVelocity ?: 0f) / (width * APART)
                tracker?.recycle()
                velocity = null
                when {
                    e.actionMasked == MotionEvent.ACTION_CANCEL || caught && !sliding -> settle(turn.value.roundToInt().toFloat())
                    sliding -> Wheel.spin(turn.value, speed, Random.nextFloat())?.let(::spin) ?: settle(Wheel.rest(turn.value, speed, downAt), speed)
                    e.x < width * (1f - SHARE) / 2f -> settle(turn.value.roundToInt() - 1f)
                    e.x > width * (1f + SHARE) / 2f -> settle(turn.value.roundToInt() + 1f)
                    else -> performClick()
                }
            }
        }
        return true
    }

    private fun settle(at: Float, speed: Float = 0f) {
        turn.animateTo(at, settings.spring(SettingsRegistry.MOVE_MOTION), speed)
        say()
    }

    /** How long it goes on is the throw's own doing, not the feel's. */
    private fun spin(spin: Wheel.Spin) {
        spinning = true
        turn.animateTo(spin.to, SpringSpec(spin.slowing, 1f), spin.speed)
    }

    /** Which home is in the middle, for who can't see it. */
    private fun say() {
        contentDescription = "Start with ${cards[Wheel.top(turn.target, cards.size)].template.name}"
    }

    // ---------------------------------------------------------------- choosing

    override fun performClick(): Boolean {
        super.performClick()
        if (chosen != null || cards.isEmpty()) return true
        val card = cards[Wheel.top(turn.value, cards.size)]
        chosen = card
        feel(Haptic.Do)
        card.home.bringToFront()
        name.bringToFront()
        turn.animateTo(turn.value.roundToInt().toFloat(), settings.spring(SettingsRegistry.MOVE_MOTION))
        host.chosen(card.template)
        focus.snapTo(0f)
        focus.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        open.animateTo(1f, settings.spring(SettingsRegistry.WELCOME_MOTION))
        return true
    }

    private fun opened() {
        val o = open.value
        name.alpha = 1f - o.coerceIn(0f, 1f)
        place()
        if (o < FOCUS_FROM || focusing || chosen == null) return
        focusing = true
        focus.snapTo(1f)
        focus.onRest = { finish() }
        focus.animateTo(0f, settings.spring(SettingsRegistry.FOCUS_MOTION))
        feel(Haptic.Arrive)
    }

    private fun finish() {
        val card = chosen ?: return
        focus.onRest = null
        host.welcomed(card.template)
    }

    private companion object {
        const val PRECISION = 0.0008f
        const val FOCUS_PRECISION = 0.02f
        const val MILLIS_PER_SECOND = 1000
        const val OPAQUE = 255
        const val HALF = 0.5f

        /** A card's size, and how far apart two stand, as shares of the screen's; where the middle one's centre is down it. */
        const val SHARE = 0.53f
        const val APART = 0.665f
        const val CENTRE = 0.43f

        /** Cards farther round than this are off the screen. */
        const val IN_SIGHT = 1.95f

        /** This many homes a second is as fast as a click can sound, and a spin lands from this near its last one. */
        const val SPIN_FAST = 16f
        const val LANDS_WITHIN = 0.42f

        /** The wheel comes in turning this many cards, and lets the others go this many. */
        const val TURNS_IN = 2f
        const val AWAY = 1f

        /** The chosen one is this much of the screen when the lens starts to turn. */
        const val FOCUS_FROM = 0.72f

        const val CORNER_DP = 26f

        /** The hairline round a card: a black one still stands out from the black. */
        const val EDGE = 0.2f

        /** The name's head start on the wheel, and how far the wheel is in when the home's own name shows. */
        const val NAME_AHEAD_MS = 420L
        const val LABEL_FROM = 0.75f
        const val FOOT_DP = 34f
        const val LABEL_GAP_DP = 34f
        const val LABEL_SP = 16f
        const val LABEL_WEIGHT = 500
    }
}
