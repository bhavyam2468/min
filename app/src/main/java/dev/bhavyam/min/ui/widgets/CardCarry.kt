package dev.bhavyam.min.ui.widgets

import android.os.SystemClock
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.widgets.WidgetPage

/**
 * Carrying a card over the page: it follows the finger, and the others make way with a tick each
 * time it comes over the middle of one (or past the last). Held at the top or bottom of the screen,
 * the page drifts along under it.
 */
class CardCarry(private val grid: WidgetGrid, private val page: WidgetPage, private val drift: (Int) -> Unit) {

    /** The card under the finger, if one is. */
    var card: WidgetCard? = null
        private set

    private var fingerX = 0f
    private var fingerY = 0f

    /** Where on the card the finger holds it. */
    private var grabX = 0f
    private var grabY = 0f

    /** What it was last over: arriving somewhere moves it, staying there doesn't. */
    private var over: WidgetCard? = null
    private var movedAt = 0L
    private var drifting = 0
    private val here = IntArray(2)

    fun lift(card: WidgetCard, rawX: Float, rawY: Float) {
        this.card = card
        over = null
        fingerX = rawX
        fingerY = rawY
        grid.getLocationOnScreen(here)
        grabX = rawX - here[0] - card.left - card.translationX
        grabY = rawY - here[1] - card.top - card.translationY
        card.raise(true)
        card.feel(Haptic.Lift)
    }

    fun to(rawX: Float, rawY: Float) {
        if (card == null) return
        fingerX = rawX
        fingerY = rawY
        follow()
        nudge()
        makeWay()
    }

    /** The page moved under it. */
    fun pageMoved() {
        follow()
        makeWay()
    }

    /** The card takes the place of the one it has arrived over. */
    private fun makeWay() {
        val card = card ?: return
        // Cards still gliding out of the way would send it back and forth between two places.
        if (SystemClock.uptimeMillis() - movedAt < SETTLE_MS) return
        val x = card.left + card.translationX + card.width / 2f
        val y = card.top + card.translationY + card.height / 2f
        var under: WidgetCard? = null
        var lowest = 0
        for (other in grid.all) {
            if (other === card) continue
            lowest = maxOf(lowest, other.bottom)
            val dx = other.width * RIM
            val dy = other.height * RIM
            if (x > other.left + dx && x < other.right - dx && y > other.top + dy && y < other.bottom - dy) under = other
        }
        val last = page.all.lastIndex
        val at = page.all.indexOfFirst { it.key == card.widget.key }
        val to = when {
            under != null && under !== over -> page.all.indexOfFirst { it.key == under.widget.key }
            under == null && y > lowest -> last
            else -> at
        }
        over = under
        if (to < 0 || to == at) return
        movedAt = SystemClock.uptimeMillis()
        card.feel(Haptic.Step)
        page.move(card.widget.key, to)
    }

    /** Keeps the card under the finger, wherever the page or its own place has moved to. */
    fun follow() {
        val card = card ?: return
        grid.getLocationOnScreen(here)
        card.translationX = fingerX - here[0] - grabX - card.left
        card.translationY = fingerY - here[1] - grabY - card.top
    }

    /** At the screen's top or bottom edge the page drifts; anywhere else it is still. */
    private fun nudge() {
        val screen = grid.rootView.height
        val edge = EDGE_DP * grid.resources.displayMetrics.density
        val way = if (fingerY < edge) -1 else if (fingerY > screen - edge) 1 else 0
        if (way == drifting) return
        drifting = way
        drift(way)
    }

    /** [gone] left the page, maybe from under the finger. */
    fun forget(gone: WidgetCard) {
        if (gone !== card) return
        card = null
        if (drifting != 0) drift(0)
        drifting = 0
    }

    /** Let go: the card glides to its place. */
    fun drop(): WidgetCard? {
        val card = card ?: return null
        this.card = null
        if (drifting != 0) drift(0)
        drifting = 0
        card.raise(false)
        card.settle()
        card.feel(Haptic.Land)
        return card
    }

    private companion object {
        /** A card counts as over another only once past this share of its edge, on every side. */
        const val RIM = 0.2f
        const val SETTLE_MS = 180L
        const val EDGE_DP = 96f
    }
}
