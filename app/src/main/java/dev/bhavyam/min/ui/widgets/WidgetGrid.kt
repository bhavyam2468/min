package dev.bhavyam.min.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.popup.MenuOption
import dev.bhavyam.min.widgets.Cells
import dev.bhavyam.min.widgets.OwnWidget
import dev.bhavyam.min.widgets.PhoneWidgets
import dev.bhavyam.min.widgets.Spans
import dev.bhavyam.min.widgets.What
import dev.bhavyam.min.widgets.WidgetFlow
import dev.bhavyam.min.widgets.WidgetPage
import kotlin.math.roundToInt

/**
 * The page's cards, flowing into its cells in order ([WidgetFlow]); with none yet, a word on how to
 * add one. When the order or a size changes, cards glide to their new places. [CardCarry] moves a card
 * that is held, [CardRing] sizes one that is held open.
 */
@SuppressLint("ViewConstructor")
class WidgetGrid(
    context: Context,
    private val settings: SettingsStore,
    private val page: WidgetPage,
    private val phone: PhoneWidgets,
    private val own: List<OwnWidget>,
    private val host: WidgetsHost,
    drift: (Int) -> Unit,
) : ViewGroup(context), Themed {

    private val cards = LinkedHashMap<String, WidgetCard>()
    private val flow = WidgetFlow()
    private var w = IntArray(0)
    private var h = IntArray(0)
    private var column = IntArray(0)
    private var row = IntArray(0)
    private var rows = 0
    private var theme: Theme? = null

    var cells = Cells(1f, 1f, 0f, NARROW)
        private set
    private var safeLeft = 0
    private var safeRight = 0
    private var safeBottom = 0

    private val hint = TextView(context).apply {
        text = HINT
        gravity = Gravity.CENTER
    }
    private val carry = CardCarry(this, page, drift)
    private val ring = CardRing(this, page, settings)

    private val onPage: () -> Unit = ::sync

    /** Hides the built-in `music` widget while Music Mode owns home, restoring it cleanly when off. */
    var hideMusic = false
        set(value) {
            if (field == value) return
            field = value
            sync()
        }

    private fun visibleWidgets() = if (!hideMusic) page.all else page.all.filterNot {
        it.what is What.Own && (it.what as What.Own).kind == MUSIC_KIND
    }

    /**
     * Makes what the cards hold, and gives them a new look, one card at a time while nothing else goes
     * on: they are ready before the page is first pulled up, and cost nothing while the home editor
     * changes the look on every frame.
     */
    private val dressOne = object : Runnable {
        override fun run() {
            val theme = theme ?: return
            val next = cards.values.firstOrNull { it.worn !== theme } ?: return
            next.applyTheme(theme)
            post(this)
        }
    }

    init {
        clipChildren = false
        addView(hint)
        sync()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        page.addListener(onPage)
        sync()
    }

    override fun onDetachedFromWindow() {
        page.removeListener(onPage)
        super.onDetachedFromWindow()
    }

    fun insets(left: Int, right: Int, bottom: Int) {
        safeLeft = left
        safeRight = right
        safeBottom = bottom
        requestLayout()
    }

    val isEmpty get() = visibleWidgets().isEmpty()

    /** Every card on the page, for the one that is carried to find its place among. */
    val all: Collection<WidgetCard> get() = cards.values

    /** The page is coming into view: every card is ready now, and says how things are. */
    fun ready() {
        dressAll()
        refresh()
    }

    fun refresh() {
        for (card in cards.values) card.own?.refresh()
    }

    private fun dressAll() {
        removeCallbacks(dressOne)
        val theme = theme ?: return
        for (card in cards.values) if (card.worn !== theme) card.applyTheme(theme)
    }

    /** At once if the page can be seen, else when things are quiet. */
    private fun dress() {
        removeCallbacks(dressOne)
        if (isShown) dressAll() else postDelayed(dressOne, QUIET_MS)
    }

    /** Closes the card that is held open; false if none was. */
    fun putAway() = ring.putAway()

    /** How far up the page is (px). */
    private var offset = 0f

    /** The page moved, maybe under a card being carried. */
    fun pageMoved(offset: Float) {
        this.offset = offset
        emerge()
        carry.pageMoved()
    }

    /**
     * What comes up over the bottom edge of the screen rises out of it: smaller and fainter until it is
     * well in. A card not laid out yet has no place to rise from; layout comes back here once it has.
     */
    private fun emerge() {
        val reach = EMERGE_DP * resources.displayMetrics.density
        for (card in cards.values) if (card.height > 0) card.emerge((offset - card.top) / minOf(reach, card.height.toFloat()))
    }

    /** Matches the cards to the page: the ones that stay keep their views, new ones grow in, gone ones shrink away. */
    private fun sync() {
        val all = visibleWidgets()
        val gone = cards.keys.filter { key -> all.none { it.key == key } }
        for (key in gone) {
            val card = cards.remove(key) ?: continue
            ring.forget(card)
            carry.forget(card)
            if (isShown) card.leave { removeView(card) } else removeView(card)
        }
        for (widget in all) {
            val card = cards[widget.key]
            if (card != null) {
                card.widget = widget
                continue
            }
            val made = WidgetCard(context, settings, this, page, phone, own, widget)
            cards[widget.key] = made
            addView(made)
            if (isShown) made.arrive()
        }
        dress()
        hint.visibility = if (all.isEmpty()) VISIBLE else GONE
        if (w.size < all.size) {
            w = IntArray(all.size)
            h = IntArray(all.size)
            column = IntArray(all.size)
            row = IntArray(all.size)
        }
        requestLayout()
    }

    // ---------------------------------------------------------------- placing

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val d = resources.displayMetrics.density
        val columns = if (width > WIDE_FROM_DP * d) WIDE else NARROW
        val gap = Globals.Space.WIDGET_GAP * d
        val wide = (width - safeLeft - safeRight - 2 * Globals.Space.EDGE * d - gap * (columns - 1)) / columns
        if (wide != cells.wide || columns != cells.columns) cells = Cells(wide, Globals.Space.WIDGET_ROW * d, gap, columns)
        val all = visibleWidgets()
        for (i in all.indices) {
            w[i] = all[i].w.coerceAtMost(columns)
            h[i] = all[i].h
        }
        rows = flow.place(columns, all.size, w, h, column, row)
        for (i in all.indices) cards[all[i].key]?.let { exactly(it, cells.width(w[i]), cells.height(h[i])) }
        val end = Globals.Space.WIDGET_END * d
        exactly(hint, cells.width(columns), end)
        setMeasuredDimension(width, (topOf(rows) + end + safeBottom).roundToInt())
    }

    private fun exactly(child: View, width: Float, height: Float) = child.measure(
        MeasureSpec.makeMeasureSpec(width.roundToInt(), MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(height.roundToInt(), MeasureSpec.EXACTLY),
    )

    private val startX get() = safeLeft + Globals.Space.EDGE * resources.displayMetrics.density

    private fun topOf(row: Int) = cells.gap + row * (cells.tall + cells.gap)

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val all = visibleWidgets()
        for (i in all.indices) {
            val card = cards[all[i].key] ?: continue
            card.place((startX + column[i] * (cells.wide + cells.gap)).roundToInt(), topOf(row[i]).roundToInt(), glide = card !== carry.card)
        }
        // Cards on their way out shrink where they were.
        for (i in 0 until childCount) (getChildAt(i) as? WidgetCard)?.let { if (it.widget.key !in cards) it.stay() }
        hint.layout(startX.roundToInt(), topOf(rows).roundToInt(), startX.roundToInt() + hint.measuredWidth, topOf(rows).roundToInt() + hint.measuredHeight)
        emerge()
        carry.follow()
        ring.settle()
    }

    /** Where the page first rests: after the last whole row that fits [room] px, or all of it when it is shorter. */
    fun peek(room: Float): Float {
        if (measuredHeight <= room) return measuredHeight.toFloat()
        var at = topOf(1) + safeBottom
        for (i in 2..rows) if (topOf(i) + safeBottom <= room) at = topOf(i) + safeBottom
        return at
    }

    /** How far up the page has to be for the whole of widget [key] to show. */
    fun endOf(key: String): Float {
        val all = visibleWidgets()
        val i = all.indexOfFirst { it.key == key }
        // It may have been added this very moment: then it is the last, and the page's end shows it.
        return if (i !in 0 until minOf(column.size, all.size) || cards[key]?.isLaidOut != true) measuredHeight.toFloat()
        else topOf(row[i] + h[i]) + safeBottom
    }

    // ---------------------------------------------------------------- holding

    fun lift(card: WidgetCard, rawX: Float, rawY: Float) {
        ring.putAway()
        carry.lift(card, rawX, rawY)
    }

    fun carry(rawX: Float, rawY: Float) = carry.to(rawX, rawY)

    /** Let go: it glides home. If it never [moved], it is held open instead, with its menu beside it. */
    fun drop(moved: Boolean) {
        val card = carry.drop() ?: return
        if (moved) return
        ring.open(card, spansOf(card))
        host.showMenu(optionsFor(card), card)
    }

    private fun spansOf(card: WidgetCard): Spans? = when (val what = card.widget.what) {
        is What.Phone -> phone.info(what.id)?.let { phone.spans(it, cells) }
        is What.Own -> own.firstOrNull { it.kind == what.kind }?.spans
    }

    private fun optionsFor(card: WidgetCard) = buildList {
        val what = card.widget.what
        if (what is What.Phone && phone.canSetUp(what.id)) add(MenuOption(Icons.sliders, "Set up") { host.setUpWidget(what.id) })
        add(MenuOption(Icons.trash, "Remove") {
            if (what is What.Phone) phone.delete(what.id)
            page.remove(card.widget.key)
        })
    }

    /** While a card is held open, the ring has the first say over every touch. */
    override fun onInterceptTouchEvent(e: MotionEvent) = ring.intercepts(e)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent) = ring.touch(e)

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        ring.draw(canvas)
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        hint.style(theme.atReadingSize, Globals.Type.DETAIL, theme.muted)
        ring.applyTheme(theme)
        dress()
    }

    private companion object {
        const val HINT = "Hold to add widgets"
        const val NARROW = 4
        const val WIDE = 8

        /** A page wider than this (a tablet, a phone on its side) has twice the columns. */
        const val WIDE_FROM_DP = 600f

        /** How far above the bottom edge (dp) a card is all there. */
        const val EMERGE_DP = 96f

        /** ms without a new look before the cards out of sight take it. */
        const val QUIET_MS = 600L

        /** Kind id of min's own music widget (hidden while Music Mode is active on home). */
        const val MUSIC_KIND = "music"
    }
}
