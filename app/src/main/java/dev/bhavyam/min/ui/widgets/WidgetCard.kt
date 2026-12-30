package dev.bhavyam.min.ui.widgets

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Outline
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.widgets.OwnWidget
import dev.bhavyam.min.widgets.OwnWidgetView
import dev.bhavyam.min.widgets.PhoneWidgets
import dev.bhavyam.min.widgets.What
import dev.bhavyam.min.widgets.Widget
import dev.bhavyam.min.widgets.WidgetColours
import dev.bhavyam.min.widgets.WidgetPage
import kotlin.math.hypot

/**
 * One widget's card: min's own on a surface, an app's as it draws itself, both with the corners
 * everything in min has. Holding it, even over its own buttons, lifts it for the [WidgetGrid] to carry.
 */
@SuppressLint("ViewConstructor")
class WidgetCard(
    context: Context,
    private val settings: SettingsStore,
    private val grid: WidgetGrid,
    private val page: WidgetPage,
    private val phone: PhoneWidgets,
    private val kinds: List<OwnWidget>,
    var widget: Widget,
) : FrameLayout(context), Themed {

    /** min's own view in this card, when it is one of those (once it is dressed). */
    var own: OwnWidgetView? = null
        private set

    /** The look it wears now; null until it is first dressed, which is also when what it holds is made. */
    var worn: Theme? = null
        private set

    /** The app's view in this card, when it is one of those, and whether it was made for the dark and in min's colours. */
    private var hosted: AppWidgetHostView? = null
    private var hostedDark = false
    private var hostedDressed = false

    private var corner = 0f
    private var lifted = false
    private var moved = false
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val hold = Runnable { lift() }

    private var placed = false
    private var fromX = 0f
    private var fromY = 0f

    /** 0 where it was … 1 in its place. */
    private val glide = Spring(PRECISION) { p ->
        translationX = fromX * (1f - p)
        translationY = fromY * (1f - p)
    }

    /** Raised under the finger; how present it is (0 not here … 1 here); and how far it has come up over the bottom edge. */
    private var raised = 0f
    private var present = 1f
    private var emerged = 1f
    private val rise = Spring(PRECISION) { raised = it; size() }
    private val presence = Spring(PRECISION) { present = it; size() }

    private fun size() {
        val here = present * (EMERGE_FROM + (1f - EMERGE_FROM) * emerged)
        val s = (1f + (Globals.Motion.LIFT_SCALE - 1f) * raised) * (Globals.Motion.POPUP_SCALE_FROM + (1f - Globals.Motion.POPUP_SCALE_FROM) * here)
        scaleX = s
        scaleY = s
        alpha = here.coerceIn(0f, 1f)
    }

    /** [p]: 0 still below the edge of the screen … 1 all there. */
    fun emerge(p: Float) {
        val now = p.coerceIn(0f, 1f)
        if (now == emerged) return
        emerged = now
        size()
    }

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, minOf(corner, view.height / 2f))
        }
        clipToOutline = true
    }

    private fun fill(content: View) {
        removeAllViews()
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun applyTheme(theme: Theme) {
        val first = worn == null
        worn = theme
        corner = theme.radiusSurface
        invalidateOutline()
        when (val what = widget.what) {
            is What.Own -> {
                if (first) own = kinds.firstOrNull { it.kind == what.kind }?.create(context)?.also { made ->
                    made.bind(what.state) { page.update(widget.key, it) }
                    fill(made.view)
                }
                own?.applyTheme(theme)
            }
            is What.Phone -> host(what, theme)
        }
        if (own == null && hosted == null) fill(TextView(context).apply {
            text = GONE_LABEL
            gravity = Gravity.CENTER
            style(theme.atReadingSize, Globals.Type.DETAIL, theme.muted)
        })
        setBackgroundColor(if (hosted == null) theme.surface else 0)
    }

    /**
     * The app's view, light or dark as min is and (unless the user would rather not) in min's colours.
     * It is made anew only when light turns to dark; its colours are given again once min's settle.
     */
    private fun host(what: What.Phone, theme: Theme) {
        val dress = settings[SettingsRegistry.WIDGET_COLOURS]
        if (hosted == null || hostedDark != theme.dark || hostedDressed != dress) {
            hostedDark = theme.dark
            hostedDressed = dress
            hosted = phone.view(if (dress) WidgetColours.dressed(context, theme) else context, what.id)?.also(::fill)
            tellSize()
        }
        removeCallbacks(colour)
        if (dress && hosted != null) postDelayed(colour, SETTLE_MS)
    }

    private val colour = Runnable { worn?.let { hosted?.setColorResources(WidgetColours.of(it)) } }

    /** An app's widget lays itself out for the size it is told. */
    private fun tellSize() {
        val view = hosted ?: return
        if (width > 0) phone.resized(view, width, height)
    }

    // ---------------------------------------------------------------- where it is

    /** Lays the card at ([x], [y]); with [glide] it goes there from where it was seen. */
    fun place(x: Int, y: Int, glide: Boolean) {
        val shifted = placed && (x != left || y != top)
        val wasX = left + translationX
        val wasY = top + translationY
        val resized = measuredWidth != width || measuredHeight != height
        layout(x, y, x + measuredWidth, y + measuredHeight)
        placed = true
        if (shifted && glide) glideFrom(wasX - x, wasY - y)
        if (!resized) return
        invalidateOutline()
        post(::tellSize)
    }

    /** Laid out right where it is (it is on its way out). */
    fun stay() = layout(left, top, right, bottom)

    /** From wherever it was carried to, to its place. */
    fun settle() = glideFrom(translationX, translationY)

    private fun glideFrom(x: Float, y: Float) {
        fromX = x
        fromY = y
        glide.snapTo(0f)
        glide.animateTo(1f, settings.spring(SettingsRegistry.MOVE_MOTION))
    }

    fun raise(up: Boolean) {
        if (up) {
            glide.stop()
            bringToFront()
        }
        rise.animateTo(if (up) 1f else 0f, settings.spring(SettingsRegistry.MOVE_MOTION))
    }

    /** Just added: it grows in. */
    fun arrive() {
        presence.snapTo(0f)
        presence.animateTo(1f, settings.spring(SettingsRegistry.POPUP_MOTION))
    }

    /** Taken off: it shrinks away, then [gone]. */
    fun leave(gone: () -> Unit) {
        removeCallbacks(hold)
        isClickable = false
        isFocusable = false
        if (present <= 0.01f) {
            gone()
            return
        }
        presence.onRest = gone
        presence.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    // ---------------------------------------------------------------- holding it

    private fun lift() {
        lifted = true
        moved = false
        parent.requestDisallowInterceptTouchEvent(true)
        // What was pressed inside lets go: this hold is the card's.
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        grid.lift(this, downX, downY)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lifted = false
                downX = e.rawX
                downY = e.rawY
                postDelayed(hold, Globals.Motion.LIFT_DELAY)
            }
            MotionEvent.ACTION_MOVE -> {
                val far = hypot(e.rawX - downX, e.rawY - downY) > slop
                if (far) removeCallbacks(hold)
                if (lifted) {
                    moved = moved || far
                    if (moved) grid.carry(e.rawX, e.rawY)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                if (lifted) {
                    lifted = false
                    grid.drop(moved || e.actionMasked == MotionEvent.ACTION_CANCEL)
                    return true
                }
            }
        }
        if (!lifted) super.dispatchTouchEvent(e)
        // Always this card's, so a hold on a widget with nothing to press still lifts it.
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        removeCallbacks(colour)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val PRECISION = 0.001f

        /** How present a card is as it first shows over the edge. */
        const val EMERGE_FROM = 0.2f
        const val GONE_LABEL = "This widget's app is gone"

        /** ms min's colours rest before an app's widget is redrawn in them: it is drawn whole each time. */
        const val SETTLE_MS = 350L
    }
}
