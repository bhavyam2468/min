package dev.bhavyam.min.ui.widgets

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.widgets.Spans
import dev.bhavyam.min.widgets.WidgetPage
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The ring round a card that is held open, with a grip on its corner. Drag the grip and the ring
 * goes with the finger while the card steps through the sizes it can have, a tick each; let go and
 * the ring closes on it again. The pieces of min's own widgets can be touched meanwhile. A touch
 * anywhere else puts the ring away, and does nothing more.
 */
class CardRing(private val grid: WidgetGrid, private val page: WidgetPage, private val settings: SettingsStore) {

    private val d = grid.resources.displayMetrics.density
    private var card: WidgetCard? = null
    private var spans: Spans? = null
    private var resizing = false
    private var swallowing = false

    /** 0 away … 1 round the card. */
    private val shown = Spring(PRECISION) { p ->
        grid.invalidate()
        if (p <= 0f && !isOpen) card = null
    }

    /** The ring's far corner: the card's own, or the finger while it is dragged. */
    private val right = Spring(PRECISION_PX) { grid.invalidate() }
    private val bottom = Spring(PRECISION_PX) { grid.invalidate() }

    private var isOpen = false
    private val box = RectF()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = LINE_DP * d
    }
    private val grip = Paint(Paint.ANTI_ALIAS_FLAG)
    private var radius = 0f

    fun applyTheme(theme: Theme) {
        line.color = theme.text
        grip.color = theme.text
        radius = theme.radiusSurface + Globals.Space.WIDGET_RING * d
    }

    fun open(card: WidgetCard, spans: Spans?) {
        this.card = card
        this.spans = spans
        isOpen = true
        right.snapTo(card.right.toFloat())
        bottom.snapTo(card.bottom.toFloat())
        shown.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        card.own?.editing = true
    }

    /** False if no card was held open. */
    fun putAway(): Boolean {
        if (!isOpen) return false
        isOpen = false
        resizing = false
        card?.own?.editing = false
        shown.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        return true
    }

    /** [gone] left the page. */
    fun forget(gone: WidgetCard) {
        if (gone !== card) return
        isOpen = false
        resizing = false
        shown.snapTo(0f)
    }

    /** The card was laid out anew: the ring closes on it, unless a finger has its corner. */
    fun settle() {
        val card = card ?: return
        if (resizing || !isOpen) return
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        right.animateTo(card.right.toFloat(), spec)
        bottom.animateTo(card.bottom.toFloat(), spec)
    }

    fun intercepts(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN) return resizing || swallowing
        swallowing = false
        val card = card?.takeIf { isOpen } ?: return false
        resizing = spans != null && hypot(e.x - right.value, e.y - bottom.value) <= REACH_DP * d
        val inside = e.x >= card.left && e.x < card.right && e.y >= card.top && e.y < card.bottom
        if (resizing) grid.parent.requestDisallowInterceptTouchEvent(true)
        else if (!inside) {
            putAway()
            swallowing = true
        }
        return resizing || swallowing
    }

    fun touch(e: MotionEvent): Boolean {
        val card = card
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (resizing && card != null) stretch(card, e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                resizing = false
                swallowing = false
                settle()
            }
        }
        return resizing || swallowing || e.actionMasked != MotionEvent.ACTION_DOWN
    }

    private fun stretch(card: WidgetCard, x: Float, y: Float) {
        val spans = spans ?: return
        val cells = grid.cells
        val (w, h) = spans.nearest(
            ((x - card.left + cells.gap) / (cells.wide + cells.gap)).roundToInt(),
            ((y - card.top + cells.gap) / (cells.tall + cells.gap)).roundToInt(),
            cells.columns,
        )
        // Never smaller than the smallest it can be, however far in the finger goes.
        right.snapTo(maxOf(x, card.left + cells.width(spans.minW.coerceAtMost(cells.columns))))
        bottom.snapTo(maxOf(y, card.top + cells.height(spans.minH)))
        if (w == card.widget.w && h == card.widget.h) return
        grid.feel(Haptic.Step)
        page.resize(card.widget.key, w, h)
    }

    fun draw(canvas: Canvas) {
        val card = card ?: return
        val p = shown.value.coerceIn(0f, 1f)
        if (p <= 0f) return
        val out = Globals.Space.WIDGET_RING * d * p
        val dx = card.translationX
        val dy = card.translationY
        box.set(card.left + dx - out, card.top + dy - out, right.value + dx + out, bottom.value + dy + out)
        line.alpha = (p * OPAQUE).toInt()
        canvas.drawRoundRect(box, radius, radius, line)
        if (spans == null) return
        // The grip sits on the ring where its corner turns.
        val turn = radius * (1f - HALF_ROOT)
        canvas.drawCircle(box.right - turn, box.bottom - turn, GRIP_DP * d * shown.value, grip)
    }

    private companion object {
        const val PRECISION = 0.002f
        const val PRECISION_PX = 0.5f
        const val OPAQUE = 255
        const val LINE_DP = 1.5f
        const val GRIP_DP = 6f

        /** How near the corner a finger takes the grip. */
        const val REACH_DP = 32f

        /** Half the square root of two: how far round a corner its middle is. */
        const val HALF_ROOT = 0.7071f
    }
}
