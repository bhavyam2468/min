package dev.bhavyam.min.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.popup.MenuOption
import dev.bhavyam.min.widgets.OwnWidget
import dev.bhavyam.min.widgets.PhoneWidgets
import dev.bhavyam.min.widgets.WidgetPage
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** What the widgets page asks of the screen it is on. */
interface WidgetsHost {
    /** The page is [offset] px up, [share] (0 … 1) of the way to where it first rests: home moves with it. */
    fun pageMoved(offset: Float, share: Float)

    /** Opens the list of widgets to add. */
    fun pickWidget()

    /** The page was held where nothing is, at ([x], [y]) on the screen: offers what can be done with it. */
    fun heldPage(x: Float, y: Float)
    fun showMenu(options: List<MenuOption>, anchor: View)
    fun setUpWidget(id: Int)
}

/**
 * The widgets page. Home and the page are one tall sheet over a wallpaper that stays put: sliding
 * home up brings the page up under it, first to rest after a few whole rows ([WidgetGrid.peek]),
 * then on, as far as there are widgets. [drag] and [release] follow a finger that is on home; on the
 * page itself a vertical drag moves it, unless what is under the finger can scroll that way. Held
 * where nothing is, it offers to add widgets.
 */
@SuppressLint("ViewConstructor")
class WidgetsLayer(
    context: Context,
    private val settings: SettingsStore,
    page: WidgetPage,
    phone: PhoneWidgets,
    own: List<OwnWidget>,
    private val host: WidgetsHost,
) : FrameLayout(context), Themed {

    private val grid = WidgetGrid(context, settings, page, phone, own, host, ::drift)
    private val spring = Spring(PRECISION) { moved(maxOf(it, 0f)) }
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fling = Globals.Motion.FLING_VELOCITY * resources.displayMetrics.density

    /** How far up the page is (px): 0 closed. */
    private var offset = 0f

    /** Whether it is open, or on its way there. */
    val isOpen get() = spring.target > 0f

    /** Whether no widget shows on it (there are none, or Music Mode hides the only one). */
    val isEmpty get() = grid.isEmpty

    /** The page's measure, for sizing what the picker shows. */
    val cells get() = grid.cells

    private var topInset = 0
    private var dragging = false

    /** Past this (px) letting go opens the page, short of it it closes; crossing it is felt as a tick. */
    private var commit = 0f
    private var past = false
    private var base = 0f
    private var downX = 0f
    private var downY = 0f
    private var velocities: VelocityTracker? = null

    /** A finger rests between the cards: long enough and it is a hold; let go before that, on an empty page, and it asks for widgets too. */
    private var resting = false
    private val hold = Runnable {
        resting = false
        host.heldPage(downX, downY)
    }

    init {
        visibility = INVISIBLE
        clipChildren = false
        // It draws nothing itself, but only a view that says it does gets its edge faded.
        setWillNotDraw(false)
        isVerticalFadingEdgeEnabled = true
        grid.hideMusic = settings[SettingsRegistry.MUSIC_MODE]
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setOnApplyWindowInsetsListener { _, insets ->
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            topInset = safe.top
            setFadingEdgeLength(topInset + (FADE_DP * resources.displayMetrics.density).toInt())
            grid.insets(safe.left, safe.right, safe.bottom)
            insets
        }
    }

    // ---------------------------------------------------------------- moving it

    /** The finger has gone [distance] px up since it took hold. */
    fun drag(distance: Float) {
        if (!dragging) {
            dragging = true
            spring.stop()
            base = offset
            // Letting go changes where it rests once it is a third of the way there, whichever way it goes.
            commit = peek() * (if (base < peek() / 2f) Globals.Motion.COMMIT_FRACTION else 1f - Globals.Motion.COMMIT_FRACTION)
            past = offset > commit
            grid.ready()
        }
        val most = most()
        val want = base + distance
        spring.snapTo(if (want <= most) maxOf(want, 0f) else most + rubberBand(want - most, height.toFloat(), Globals.Motion.RUBBER_BAND))
        val now = offset > commit
        if (now != past) feel(if (now) Haptic.Arm else Haptic.Disarm)
        past = now
    }

    /** Let go at [velocity] px/s (negative is up). */
    fun release(velocity: Float) {
        dragging = false
        val up = -velocity
        val peek = peek()
        val coast = settings.spring(SettingsRegistry.COAST_MOTION)
        val lands = offset + up / sqrt(coast.stiffness)
        when {
            offset > most() -> go(most(), up)
            // Down among the widgets it coasts on; flicked hard enough back up, it goes all the way home.
            offset > peek && lands > peek -> coastTo(lands.coerceAtMost(most()), up, coast)
            offset > peek -> go(if (lands < -peek) 0f else peek, up)
            up > fling || (up > -fling && offset > commit) -> go(peek, up)
            else -> go(0f, up)
        }
    }

    /** On at [up] px/s until it rests at [to], only ever slowing, the way a thing slid along a table does. */
    private fun coastTo(to: Float, up: Float, coast: SpringSpec) {
        val least = sqrt(coast.stiffness)
        val most = sqrt(settings.spring(SettingsRegistry.PAGE_MOTION).stiffness)
        val rate = if (to == offset) most else (up / (to - offset)).coerceIn(least, most)
        spring.animateTo(to, SpringSpec(rate * rate, 1f), up)
    }

    /** The widget the page opens to show, and the opening itself: a frame later, once one just added has its place. */
    private var show: String? = null
    private val rise = Runnable { go(maxOf(peek(), show?.let(grid::endOf) ?: 0f).coerceAtMost(most()), 0f) }

    /** Opens the page; with [show], far enough that the widget with that key is seen. */
    fun open(show: String? = null) {
        this.show = show
        visibility = VISIBLE
        grid.ready()
        removeCallbacks(rise)
        post(rise)
    }

    fun close() {
        removeCallbacks(rise)
        grid.putAway()
        go(0f, 0f)
    }

    /** Closed at once (the launcher went to the background). */
    fun reset() {
        removeCallbacks(rise)
        dragging = false
        grid.putAway()
        spring.snapTo(0f)
    }

    /** Back: puts away a widget held open, then the page itself. */
    fun back(): Boolean {
        if (grid.putAway()) return true
        if (!isOpen) return false
        close()
        return true
    }

    /** Shows what widgets say now. */
    fun refresh() {
        if (isOpen) grid.refresh()
    }

    /** Hides the `music` widget while Music Mode is on, restoring it cleanly when turned off. */
    fun setMusicMode(on: Boolean) {
        grid.hideMusic = on
    }

    private fun go(to: Float, velocity: Float) = spring.animateTo(to, settings.spring(SettingsRegistry.PAGE_MOTION), velocity)

    /** A widget is carried at the page's top (−1) or bottom (1) edge: the page drifts that way; 0 stops it. */
    private fun drift(way: Int) {
        val to = if (way > 0) most() else minOf(peek(), offset)
        if (way == 0) spring.stop() else if (spring.target != to) spring.animateTo(to, settings.spring(SettingsRegistry.DRIFT_MOTION))
    }

    private fun most() = grid.measuredHeight.toFloat()

    private fun peek() = grid.peek(height * PEEK_SHARE)

    private fun moved(at: Float) {
        offset = at
        grid.translationY = height - at
        visibility = if (at > 0f) VISIBLE else INVISIBLE
        grid.pageMoved(at)
        val peek = peek()
        host.pageMoved(at, if (peek > 0f) (at / peek).coerceIn(0f, 1f) else 0f)
    }

    /** Widgets fade out under the status bar once the page reaches it. */
    override fun getTopFadingEdgeStrength() = ((offset - (height - topInset)) / maxOf(topInset, 1)).coerceIn(0f, 1f)

    override fun getBottomFadingEdgeStrength() = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        grid.measure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        grid.layout(0, 0, grid.measuredWidth, grid.measuredHeight)
        grid.translationY = height - offset
        // With a widget gone, the page may be further up than it now reaches.
        if (!dragging && spring.target > most()) post { go(most(), 0f) }
    }

    // ---------------------------------------------------------------- a finger on the page

    private fun onPage(e: MotionEvent) = e.y >= height - offset

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                // A finger on a page still moving catches it.
                if (spring.isRunning && onPage(e)) {
                    take(e)
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.rawY - downY
                val vertical = abs(dy) > slop && abs(dy) > abs(e.rawX - downX)
                if (vertical && !scrolls(grid, e.x, e.y - grid.translationY, if (dy < 0) 1 else -1)) {
                    take(e)
                    return true
                }
            }
        }
        return false
    }

    /** It is no longer a finger at rest. */
    private fun stir() {
        resting = false
        removeCallbacks(hold)
    }

    /** The page follows the finger from here on. */
    private fun take(e: MotionEvent) {
        stir()
        downY = e.rawY
        drag(0f)
        velocities?.recycle()
        velocities = VelocityTracker.obtain()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            // Above the page is home: its touches are home's.
            if (!onPage(e)) return false
            resting = !dragging
            if (resting) postDelayed(hold, Globals.Motion.LIFT_DELAY)
            return true
        }
        if (!dragging) {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (hypot(e.rawX - downX, e.rawY - downY) > slop) stir()
                    if (abs(e.rawY - downY) > slop) take(e)
                }
                MotionEvent.ACTION_UP -> {
                    if (resting && grid.isEmpty) host.pickWidget()
                    stir()
                }
                MotionEvent.ACTION_CANCEL -> stir()
            }
            return true
        }
        velocities?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> drag(downY - e.rawY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocities?.computeCurrentVelocity(MILLIS_PER_SECOND)
                release(velocities?.yVelocity ?: 0f)
                velocities?.recycle()
                velocities = null
            }
        }
        return true
    }

    /** Whether something under ([x], [y]) in [view] can still scroll [way] (a list inside a widget). */
    private fun scrolls(view: View, x: Float, y: Float, way: Int): Boolean {
        if (view !== grid && view.canScrollVertically(way)) return true
        if (view !is ViewGroup) return false
        for (i in view.childCount - 1 downTo 0) {
            val child = view.getChildAt(i)
            val cx = x + view.scrollX - child.left
            val cy = y + view.scrollY - child.top
            val under = child.visibility == VISIBLE && cx >= 0 && cy >= 0 && cx < child.width && cy < child.height
            if (under && scrolls(child, cx, cy, way)) return true
        }
        return false
    }

    override fun applyTheme(theme: Theme) = grid.applyTheme(theme)

    private companion object {
        const val PRECISION = 0.5f
        const val MILLIS_PER_SECOND = 1000

        /** The most of the screen the page takes where it first rests, so home is only slid up a bit. */
        const val PEEK_SHARE = 0.5f

        /** How far below the status bar widgets begin to fade as they pass under it. */
        const val FADE_DP = 12f
    }
}
