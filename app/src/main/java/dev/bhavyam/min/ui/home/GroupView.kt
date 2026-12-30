package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.clock.ClockRoll
import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.groups.IconTint
import dev.bhavyam.min.groups.RowForm
import dev.bhavyam.min.groups.Slot
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.AppIcons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Grid
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.Tokens
import dev.bhavyam.min.ui.common.ButtonDrawable
import dev.bhavyam.min.ui.common.LevelView
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.columnGravity
import dev.bhavyam.min.ui.common.styleCaps
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * One group of home (the list template): its name (when it has one, sized by its own step) above its
 * rows, one row per thing in the `appStyle` button look, lined up to the side of home it is anchored
 * to. Anything search finds can be a row: an app opens, a switch flips in place and says how it is
 * now, a level is dragged right in its row. Row padding, gaps and corners are in em of the row text,
 * so they grow with the `appSize` token; the gaps follow the row padding down to nothing.
 *
 * Touching a row brings it slightly forward while its neighbours give way on soft springs (more for
 * the nearest); sliding off cancels the launch, vertical drags yield immediately to home's pull-down
 * and pull-up, and on an app launch the tapped name stays last while others step back. Live status
 * values (*On*, *54%*, *3 to do*) roll changed characters in place as the row makes room smoothly.
 * Added and removed rows animate in and out in the same motion language; landing a carried card
 * nudges its nearest neighbours.
 *
 * While something is carried over home, [hint] opens a gap where it would land and closes the one it
 * left, and [picture] draws the card that is carried. In the editor, [showNameHint] floats a faint
 * name where an unnamed group's name would go, without moving anything.
 */
@SuppressLint("ViewConstructor")
class GroupView(
    context: Context,
    private val settings: SettingsStore,
    private val icons: AppIcons,
    private val onTap: (SearchItem, View) -> Unit,
    private val onHold: (SearchItem, View) -> Unit,
) : LinearLayout(context), Themed {

    private var theme: Theme? = null

    /**
     * Space between this view's side and the row text. Plain and ghost rows have no visible edge,
     * so home lines their text, not their padding, up with the screen edge; others line up their shape.
     */
    var inset = 0f
        private set

    /** Which side rows align to: the anchor column (0 left · 1 centre · 2 right) home placed them in. */
    var column = 0
        set(value) {
            if (field == value) return
            field = value
            gravity = columnGravity(value)
            for (i in 0 until childCount) (getChildAt(i) as? Row)?.syncColumn()
        }

    /** The gap a carried card needs in the list: a row's height and the space between rows. */
    private var space = 0f

    /** Home's box and dots, which icons alone line up with (see [IconGrid.of]). */
    private var room = 0f
    private var dotsAcross = Grid.DEFAULT.across
    private var dotY = 0f

    /** Where icons alone stand; null while there are names. */
    var grid: IconGrid? = null
        private set

    private val alone get() = shown.form == RowForm.Icons

    /** Which group of home this is (its index), and what it holds. */
    var index = 0
        private set
    private var shown = HomeGroup("", emptyList())

    /** Styled like the name, never added: measures and draws the hint while it is unnamed. */
    private val probe = Header(context, NAME_HINT)
    private val hintBox = RectF()

    /** 0 … 1: how much the name hint shows. */
    private val hints = Spring(PRECISION_ALPHA) { invalidate() }

    /** Currently finger-pressed row, or null. */
    private var pressedRow: Row? = null

    /** Row currently hidden while its carried card glides into it. */
    private var hiddenCarryId: String? = null

    /** Post-unlock arrival progress (0 … 1) driven by [BlockMotion.arrive]. */
    private var arrival = 1f

    // Reusable maps for diffing rows in setGroup without extra allocations.
    private val existingRows = HashMap<String, Row>()
    private val oldParentY = HashMap<View, Float>()
    private val oldParentX = HashMap<View, Float>()

    /** Rows glide across too when the group is, or was, a grid; a list only moves up and down. */
    private var flipAcross = false
    private val nextChildren = ArrayList<View>()
    private var pendingFlip = false

    /** Pooled snapshots of removed rows animating out in [dispatchDraw]. */
    private val ghosts = Array(MAX_GHOSTS) { Ghost() }
    private val ghostPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Safety reset if a tapped app didn't cover the launcher (e.g. an action that stayed in min). */
    private val clearLaunch = Runnable { resetInteraction(immediate = false) }

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
    }

    /** Shows [group] (the [index]th of home), each id turned back into what search found ([resolve]); ids it can't find are skipped. */
    fun setGroup(index: Int, group: HomeGroup, resolve: (String) -> SearchItem?) {
        val hadItems = shown.items.isNotEmpty()
        val sameGroup = hadItems && this.index == index && hasOverlap(shown.items, group.items)
        val animate = isLaidOut && sameGroup
        flipAcross = alone || group.form == RowForm.Icons
        this.index = index
        shown = group

        existingRows.clear()
        oldParentY.clear()
        oldParentX.clear()
        nextChildren.clear()
        var oldHeader: Header? = null
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (animate) {
                oldParentY[v] = top + v.top + v.translationY
                oldParentX[v] = left + v.left + v.translationX + anchorPivotX(v.width)
            }
            when (v) {
                is Header -> oldHeader = v
                is Row -> v.item?.id?.let { existingRows[it] = v }
            }
        }

        if (group.name.isNotEmpty()) {
            val header = oldHeader?.also { it.text = group.name } ?: Header(context, group.name).also {
                if (animate) it.beginAppear()
            }
            nextChildren += header
        }
        for ((i, id) in group.items.withIndex()) {
            val item = resolve(id) ?: continue
            val reused = existingRows.remove(id)
            val row = if (reused != null) {
                reused.index = i
                reused.bind(item)
                reused
            } else {
                Row(context, i).also {
                    it.bind(item)
                    if (animate && id != hiddenCarryId) it.beginAppear()
                }
            }
            nextChildren += row
        }

        if (animate && existingRows.isNotEmpty()) {
            for (removed in existingRows.values) {
                if (removed === pressedRow) pressedRow = null
                if (removed.alpha > MIN_GHOST_ALPHA && removed.width > 0 && removed.height > 0) {
                    spawnGhost(removed)
                }
            }
        } else {
            pressedRow = null
        }

        removeAllViews()
        for (i in nextChildren.indices) addView(nextChildren[i])
        pendingFlip = animate
        existingRows.clear()
        nextChildren.clear()
        theme?.let(::applyTheme)
        if (hiddenCarryId != null) {
            val h = indexOfId(hiddenCarryId!!)
            if (h >= 0) (getChildAt(h) as? Child)?.setCarryHidden(true)
        }
    }

    private fun hasOverlap(a: List<String>, b: List<String>): Boolean {
        for (i in a.indices) {
            val id = a[i]
            for (j in b.indices) if (b[j] == id) return true
        }
        return false
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val g = grid
        if (g == null) super.onLayout(changed, l, t, r, b) else layIcons(g, r - l)
        measureSpace()
        if (!pendingFlip) return
        pendingFlip = false
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val prevY = oldParentY[v] ?: continue
            val delta = prevY - (t + v.top)
            val child = v as Child
            child.gapShift.snapTo(0f)
            child.gapShiftX.snapTo(0f)
            glide(child.layoutShift, delta, spec)
            glide(child.layoutShiftX, if (flipAcross) oldParentX.getValue(v) - (l + v.left + anchorPivotX(v.width)) else 0f, spec)
        }
        oldParentY.clear()
        oldParentX.clear()
    }

    private fun glide(shift: Spring, from: Float, spec: SpringSpec) {
        shift.snapTo(if (abs(from) > FLIP_EPSILON) from else 0f)
        if (shift.value != 0f) shift.animateTo(0f, spec)
    }

    /** Home is [room] px wide inside its edges, with [across] dots over that and [dotY] px between lines of them. */
    fun setRoom(room: Float, across: Int, dotY: Float) {
        if (this.room == room && dotsAcross == across && this.dotY == dotY) return
        this.room = room
        dotsAcross = across
        this.dotY = dotY
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        grid = null
        if (!alone || room <= 0f) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (i in 0 until childCount) getChildAt(i).measure(free, free)
        val first = childCount - rowCount
        val cell = getChildAt(first)?.measuredWidth ?: 0
        val g = IconGrid.of(rowCount, shown.columns, shown.spread / HomeGroup.SPREAD_DOTS.toFloat(), cell, room, dotsAcross, dotY)
        grid = g
        val name = getChildAt(0) as? Header
        setMeasuredDimension(maxOf(g.width, name?.measuredWidth ?: 0), g.height + nameHeight())
    }

    private val rowCount get() = childCount - if (getChildAt(0) is Header) 1 else 0

    /** What the name takes above the icons, with the space under it. */
    private fun nameHeight(): Int {
        val name = getChildAt(0) as? Header ?: return 0
        return name.measuredHeight + (theme?.let { rowEm(it, rowPad(it.tokens)) } ?: 0f).toInt()
    }

    private fun layIcons(g: IconGrid, w: Int) {
        val head = nameHeight()
        val first = childCount - rowCount
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val x = if (i < first) across(w - v.measuredWidth) else across(w - g.width) + g.x(i - first, column)
            val y = if (i < first) 0 else head + g.y(i - first)
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
        }
    }

    /** A plain row's height (one with a level under its name is taller) and the space after it. */
    private fun measureSpace() {
        var row = Int.MAX_VALUE
        for (i in 0 until childCount) (getChildAt(i) as? Row)?.let { row = minOf(row, it.height) }
        space = if (row == Int.MAX_VALUE) 0f else (row + (theme?.let(::rowGap) ?: 0)).toFloat()
    }

    /** Where in [spare] px something lined up with this group's side starts. */
    private fun across(spare: Int) = spare * column / 2

    /** Re-reads how live rows are now (a switch flipped, a level moved elsewhere). */
    fun refreshLive() {
        for (i in 0 until childCount) (getChildAt(i) as? Row)?.refresh()
    }

    @SuppressLint("RtlHardcoded") // anchors are places on the screen, not reading directions
    override fun applyTheme(theme: Theme) {
        this.theme = theme
        val t = theme.tokens
        inset = if (theme.appStyle.hasShape) 0f else rowEm(theme, if (alone) rowPad(t) else t.padX)
        probe.style(theme)
        probe.paint.color = Theme.withAlpha(theme.muted, Globals.Alpha.OUTLINE)
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            child.style(theme)
            ((child as View).layoutParams as LayoutParams).topMargin = if (i == 0) 0 else rowGap(theme)
        }
        requestLayout()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            resetInteraction(immediate = true)
            clearGhosts()
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(clearLaunch)
        clearGhosts()
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------ name

    val name get() = shown.name

    fun showNameHint(on: Boolean) = hints.animateTo(if (on) 1f else 0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))

    /**
     * Where the name is, in this view's coordinates; unnamed, the line just above the first row where
     * a name would go. False if the group shows nothing (yet).
     */
    fun nameBounds(out: RectF): Boolean {
        val first = getChildAt(0)
        if (first == null || !first.isLaidOut) return false
        if (first is Header) {
            out.set(first.left.toFloat(), first.top + first.translationY, first.right.toFloat(), first.bottom + first.translationY)
            return true
        }
        val w = probe.paint.measureText(NAME_HINT_SHOWN) + probe.paddingLeft + probe.paddingRight
        val left = when (column) {
            0 -> 0f
            1 -> (width - w) / 2f
            else -> width - w
        }
        val bottom = first.top + first.translationY
        out.set(left, bottom - probe.paint.fontSpacing, left + w, bottom)
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        drawGhosts(canvas)
        super.dispatchDraw(canvas)
        val h = hints.value
        if (h <= 0f || shown.name.isNotEmpty() || !nameBounds(hintBox)) return
        val paint = probe.paint
        val color = paint.color
        paint.alpha = (h.coerceIn(0f, 1f) * Color.alpha(color)).toInt()
        canvas.drawText(NAME_HINT_SHOWN, hintBox.left + probe.paddingLeft, hintBox.bottom - paint.descent(), paint)
        paint.color = color
    }

    // ------------------------------------------------------------------ finger response & arrival

    /** Finger went down on [row]: bring it forward and part its neighbours softly. */
    private fun pressRow(row: Row) {
        removeCallbacks(clearLaunch)
        pressedRow = row
        val pressedIndex = indexOfChild(row)
        if (pressedIndex < 0) return
        val pressSpec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        val partSpec = settings.spring(SettingsRegistry.OVERLAY_MOTION)
        val pushMax = NEIGHBOR_PUSH_DP * density
        val nudgeX = if (grid != null) 0f else rowNudgeX(column, PRESS_NUDGE_DP * density)
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            child.launchAlpha.animateTo(1f, partSpec)
            if (i == pressedIndex) {
                child.touchScale.animateTo(PRESS_SCALE, pressSpec)
                child.touchX.animateTo(nudgeX, pressSpec)
                child.touchShift.animateTo(0f, pressSpec)
            } else {
                child.touchScale.animateTo(1f, partSpec)
                child.touchX.animateTo(0f, partSpec)
                // Icons in a grid have neighbours all round: only the touched one comes forward.
                child.touchShift.animateTo(if (grid != null) 0f else neighborPush(i, pressedIndex, pushMax), partSpec)
            }
        }
    }

    /** Finger lifted without launching, slid off, or yielded to a pull: settle back to rest. */
    private fun releaseRow(row: Row) {
        if (pressedRow !== row) return
        pressedRow = null
        val spec = settings.spring(SettingsRegistry.OVERLAY_MOTION)
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            child.touchScale.animateTo(1f, spec)
            child.touchX.animateTo(0f, spec)
            child.touchShift.animateTo(0f, spec)
        }
    }

    /** Tap-launch: neighbours step back first so the launched name stays last. */
    private fun launchRow(row: Row) {
        pressedRow = null
        val tappedIndex = indexOfChild(row)
        if (tappedIndex < 0) return
        val spec = settings.spring(SettingsRegistry.OVERLAY_MOTION)
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            if (i == tappedIndex) {
                child.launchAlpha.animateTo(1f, spec)
                child.touchScale.animateTo(PRESS_SCALE, spec)
                child.touchShift.animateTo(0f, spec)
            } else {
                child.launchAlpha.animateTo(LAUNCH_OTHER_ALPHA, spec)
                child.touchScale.animateTo(1f, spec)
                child.touchX.animateTo(0f, spec)
                child.touchShift.animateTo(0f, spec)
            }
        }
        removeCallbacks(clearLaunch)
        postDelayed(clearLaunch, LAUNCH_RESET_MS)
    }

    private fun resetInteraction(immediate: Boolean) {
        removeCallbacks(clearLaunch)
        pressedRow = null
        val spec = settings.spring(SettingsRegistry.OVERLAY_MOTION)
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            if (immediate) {
                child.launchAlpha.snapTo(1f)
                child.touchScale.snapTo(1f)
                child.touchX.snapTo(0f)
                child.touchShift.snapTo(0f)
            } else {
                child.launchAlpha.animateTo(1f, spec)
                child.touchScale.animateTo(1f, spec)
                child.touchX.animateTo(0f, spec)
                child.touchShift.animateTo(0f, spec)
            }
        }
    }

    /** Post-unlock row cascade driven by [BlockMotion.arrive] (0 hidden … 1 at rest). */
    internal fun setArrival(p: Float) {
        val clamped = p.coerceIn(0f, 1f)
        if (clamped == arrival) return
        arrival = clamped
        val n = childCount
        val rise = ROW_ARRIVE_DP * density
        for (i in 0 until n) {
            val local = arrivalShare(clamped, i, n)
            (getChildAt(i) as Child).setArrival(local, (1f - local) * rise)
        }
    }

    // ------------------------------------------------------------------ carrying

    /** A picture of [item] as a row of home, for carrying it. */
    fun picture(item: SearchItem): Bitmap? {
        val t = theme ?: return null
        val row = Row(context, 0)
        row.bind(item)
        row.style(t)
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        row.measure(free, free)
        row.layout(0, 0, row.measuredWidth, row.measuredHeight)
        if (row.width <= 0 || row.height <= 0) return null
        return Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888).also { row.draw(Canvas(it)) }
    }

    /**
     * Where something dropped at ([x], [y]) (this view's own coordinates) would land in this group, or
     * null when it is beyond half a card from its rows (or further than [Globals.Space.DROP_REACH] beside them).
     */
    fun slotAt(x: Float, y: Float): Slot? {
        val reach = Globals.Space.DROP_REACH * density
        val half = space / 2f
        if (x < -reach || x > width + reach || y < -half || y > height + half) return null
        grid?.let { g ->
            val first = childCount - rowCount
            val k = g.placeAt(x - across(width - g.width), y - nameHeight(), column)
            val row = getChildAt(first + minOf(k, g.count - 1)) as Row
            return Slot(index, if (k < g.count) row.index else row.index + 1)
        }
        var last = -1
        for (i in 0 until childCount) {
            val row = getChildAt(i) as? Row ?: continue
            if (y < (row.top + row.bottom) / 2f) return Slot(index, row.index)
            last = row.index
        }
        return Slot(index, last + 1)
    }

    /**
     * Opens a gap at [slot] (none: null, or in another group) for the card, and closes the one [carried] (an id on home, or
     * null) left. The block stays anchored: what moves is split above and below by [alignY].
     */
    fun hint(slot: Slot?, carried: String?, alignY: Float) {
        val into = slot?.takeIf { it.group == index }?.let(::childIndexOf) ?: -1
        val from = carried?.let(::indexOfId) ?: -1
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        grid?.let {
            hintIcons(it, into, from, alignY, spec)
            return
        }
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            val gap = if (into >= 0) space * ((if (i >= into) 1f else 0f) - alignY) else 0f
            val hole = if (from >= 0) space * ((if (i > from) 1f else 0f) - alignY) else 0f
            child.gapShift.animateTo(gap - hole, spec)
            child.setCarryHidden(i == from)
        }
    }

    /** The same among icons: each moves to its place in the grid as it would be, without [from] and with a gap at [into] (child indices; −1: none). */
    private fun hintIcons(g: IconGrid, into: Int, from: Int, alignY: Float, spec: SpringSpec) {
        val first = childCount - rowCount
        val next = g.copy(count = g.count - (if (from >= 0) 1 else 0) + (if (into >= 0) 1 else 0))
        val dx = across(g.width - next.width)
        val dy = (g.height - next.height) * alignY
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            var k = i - first
            if (from in 0 until i) k--
            if (into in 0..i) k++
            // The one carried off leaves no place behind; the name only rises with the icons.
            val stays = i < first || i == from
            child.gapShiftX.animateTo(if (stays) 0f else (dx + next.x(k, column) - g.x(i - first, column)).toFloat(), spec)
            child.gapShift.animateTo(if (stays) (if (i < first) dy else 0f) else dy + next.y(k) - g.y(i - first), spec)
            child.setCarryHidden(i == from)
        }
    }

    /** The view a new card at [slot] would push down first (the child count: none). */
    private fun childIndexOf(slot: Slot): Int {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child is Row && child.index >= slot.index) return i
        }
        return childCount
    }

    private fun indexOfId(id: String): Int {
        for (i in 0 until childCount) if ((getChildAt(i) as? Row)?.item?.id == id) return i
        return -1
    }

    /** The carry is over: gaps close, and the row with [hidden] stays invisible until its card lands. */
    fun endHint(hidden: String?) {
        hiddenCarryId = hidden
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            child.gapShift.animateTo(0f, spec)
            child.gapShiftX.animateTo(0f, spec)
            val hide = child is Row && child.item?.id == hidden
            if (hide) child.appear.snapTo(1f)
            child.setCarryHidden(hide)
        }
    }

    /**
     * Called by [CarryLayer] at the instant a carried card touches down in its slot: reveals the row
     * with a subtle settle pop and sends a brief spring impulse outward through its nearest neighbours.
     */
    internal fun onLanded(id: String) {
        val landedIndex = indexOfId(id)
        if (landedIndex < 0) return
        val popSpec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        val nudgeSpec = settings.spring(SettingsRegistry.MOVE_MOTION)
        val baseVel = LAND_NUDGE_VELOCITY_DP * density
        for (i in 0 until childCount) {
            val child = getChildAt(i) as Child
            if (i == landedIndex) {
                child.setCarryHidden(false)
                child.touchScale.snapTo(LAND_POP_SCALE)
                child.touchScale.animateTo(1f, popSpec)
            } else {
                val vel = if (grid != null) 0f else landingNudgeVelocity(i, landedIndex, baseVel)
                if (vel != 0f) child.touchShift.animateTo(0f, nudgeSpec, startVelocity = vel)
            }
        }
    }

    /** Where the row showing [id] is, in this view's coordinates; false if there is none (yet). */
    fun rowBounds(id: String, out: RectF): Boolean {
        val i = indexOfId(id)
        if (i < 0) return false
        val row = getChildAt(i)
        if (!row.isLaidOut) return false
        out.set(row.left.toFloat(), row.top + row.translationY, row.right.toFloat(), row.bottom + row.translationY)
        return true
    }

    private fun rowEm(theme: Theme, v: Float) = theme.em(v * theme.tokens.appSize * Globals.Space.ROW_EM)

    /** How much of the padding token a row itself takes, above and below; what is under or over that is between the rows ([rowGap]). */
    private fun rowPad(t: Tokens) = t.padY.coerceIn(0f, Tokens.PAD_Y_FULL)

    /** Between two rows: those with a background keep a little apart and never overlap; bare names may come nearer than touching. */
    private fun rowGap(theme: Theme): Int {
        val t = theme.tokens
        val between = 2f * rowEm(theme, t.padY - rowPad(t))
        return if (theme.appStyle.hasShape) (theme.em(t.appSize * Globals.Space.APP_ROW_GAP * rowPad(t) / Globals.DEFAULT_TOKENS.padY) + between.coerceAtLeast(0f)).toInt()
        else between.toInt()
    }

    // ------------------------------------------------------------------ exiting row ghosts

    private fun spawnGhost(row: Row) {
        val slot = ghosts.firstOrNull { !it.active } ?: ghosts[0]
        slot.clear()
        val bmp = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
        row.draw(Canvas(bmp))
        slot.bitmap = bmp
        slot.left = row.left.toFloat()
        slot.parentY = top + row.top + row.translationY
        slot.pivotX = when (column) {
            0 -> 0f
            1 -> row.width * 0.5f
            else -> row.width.toFloat()
        }
        slot.pivotY = row.height * 0.5f
        slot.active = true
        slot.progress.snapTo(1f)
        slot.progress.animateTo(0f, settings.spring(SettingsRegistry.MOVE_MOTION))
    }

    private fun drawGhosts(canvas: Canvas) {
        val drift = EXIT_DRIFT_DP * density
        for (i in ghosts.indices) {
            val g = ghosts[i]
            val bmp = g.bitmap ?: continue
            if (!g.active) continue
            val p = g.progress.value.coerceIn(0f, 1f)
            if (p <= MIN_DRAW_ALPHA) continue
            val s = GHOST_EXIT_SCALE + (1f - GHOST_EXIT_SCALE) * p
            val drawY = g.parentY - top - (1f - p) * drift
            ghostPaint.alpha = (p * OPAQUE).toInt()
            val save = canvas.save()
            canvas.translate(g.left + g.pivotX, drawY + g.pivotY)
            canvas.scale(s, s)
            canvas.translate(-g.pivotX, -g.pivotY)
            canvas.drawBitmap(bmp, 0f, 0f, ghostPaint)
            canvas.restoreToCount(save)
        }
    }

    private fun clearGhosts() {
        for (i in ghosts.indices) ghosts[i].clear()
    }

    private inner class Ghost {
        var active = false
        var bitmap: Bitmap? = null
        var left = 0f
        var parentY = 0f
        var pivotX = 0f
        var pivotY = 0f
        val progress = Spring(PRECISION_ALPHA) { invalidate() }.also {
            it.onRest = { if (active && it.value <= 0f) clear() }
        }

        fun clear() {
            active = false
            progress.snapTo(0f)
            bitmap?.recycle()
            bitmap = null
        }
    }

    // ------------------------------------------------------------------ children

    /** The name or one of the rows: combines drop gap, finger reaction, mutation FLIP, and arrival. */
    private interface Child {
        val gapShift: Spring
        val gapShiftX: Spring
        val touchShift: Spring
        val layoutShift: Spring
        val layoutShiftX: Spring
        val touchX: Spring
        val touchScale: Spring
        val launchAlpha: Spring
        val appear: Spring
        fun style(theme: Theme)
        fun setCarryHidden(hidden: Boolean)
        fun setArrival(alpha: Float, rise: Float)
        fun beginAppear()
    }

    private inner class Header(context: Context, name: String) : TextView(context), Child {
        override val gapShift = Spring(PRECISION) { applyTransform() }
        override val gapShiftX = Spring(PRECISION) { applyTransform() }
        override val touchShift = Spring(PRECISION) { applyTransform() }
        override val layoutShift = Spring(PRECISION) { applyTransform() }
        override val layoutShiftX = Spring(PRECISION) { applyTransform() }
        override val touchX = Spring(PRECISION) { applyTransform() }
        override val touchScale = Spring(SCALE_PRECISION) { applyTransform() }
        override val launchAlpha = Spring(PRECISION_ALPHA) { applyTransform() }
        override val appear = Spring(PRECISION_ALPHA) { applyTransform() }

        private var carryHidden = false
        private var arrivalAlpha = 1f
        private var arrivalRise = 0f

        init {
            text = name
            isSingleLine = true
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            touchScale.snapTo(1f)
            launchAlpha.snapTo(1f)
            appear.snapTo(1f)
        }

        override fun style(theme: Theme) {
            styleCaps(theme, theme.tokens.appSize * Globals.Type.SECTION * Globals.Type.NAME_STEP_RATIO.pow(shown.nameStep))
            // Lined up with the row text, not the row shapes.
            val padX = rowEm(theme, theme.tokens.padX).toInt()
            setPadding(padX, 0, padX, 0)
        }

        override fun setCarryHidden(hidden: Boolean) {
            if (carryHidden == hidden) return
            carryHidden = hidden
            applyTransform()
        }

        override fun setArrival(alpha: Float, rise: Float) {
            arrivalAlpha = alpha
            arrivalRise = rise
            applyTransform()
        }

        override fun beginAppear() {
            appear.snapTo(0f)
            appear.animateTo(1f, settings.spring(SettingsRegistry.MOVE_MOTION))
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            pivotX = anchorPivotX(w)
            pivotY = h * 0.5f
        }

        private fun applyTransform() {
            val a = appear.value.coerceIn(0f, 1f)
            val appearRise = (1f - a) * ENTER_RISE_DP * density
            val appearScale = ENTER_SCALE_FROM + (1f - ENTER_SCALE_FROM) * a
            translationX = gapShiftX.value + touchX.value + layoutShiftX.value
            translationY = gapShift.value + touchShift.value + layoutShift.value + appearRise + arrivalRise
            val s = touchScale.value * appearScale
            scaleX = s
            scaleY = s
            alpha = if (carryHidden) 0f else (launchAlpha.value.coerceIn(0f, 1f) * a * arrivalAlpha)
        }
    }

    private inner class Row(context: Context, var index: Int) : LinearLayout(context), Child {
        override val gapShift = Spring(PRECISION) { applyTransform() }
        override val gapShiftX = Spring(PRECISION) { applyTransform() }
        override val touchShift = Spring(PRECISION) { applyTransform() }
        override val layoutShift = Spring(PRECISION) { applyTransform() }
        override val layoutShiftX = Spring(PRECISION) { applyTransform() }
        override val touchX = Spring(PRECISION) { applyTransform() }
        override val touchScale = Spring(SCALE_PRECISION) { applyTransform() }
        override val launchAlpha = Spring(PRECISION_ALPHA) { applyTransform() }
        override val appear = Spring(PRECISION_ALPHA) { applyTransform() }

        private val button = ButtonDrawable().apply { callback = this@Row }
        private val press = PressDrawable(settings).apply { callback = this@Row }
        private val mark = MarkView(context, settings, icons)
        private val label = LiveLabel(context)
        private val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        private val level = LevelView(context, settings).apply { onChange = { refresh() } }
        private var carryHidden = false
        private var arrivalAlpha = 1f
        private var arrivalRise = 0f
        private var slidOff = false
        private val ensureReleased = Runnable { if (pressedRow === this) releaseRow(this) }
        private var widthAnimating = false
        private val boxWidth = Spring(PRECISION) { invalidate() }.also {
            it.onRest = {
                if (widthAnimating) {
                    widthAnimating = false
                    label.trimAfterShrink()
                    invalidate()
                }
            }
        }

        var item: SearchItem? = null
            private set

        init {
            orientation = VERTICAL
            gravity = columnGravity(column)
            setWillNotDraw(false)
            isClickable = true
            isLongClickable = true
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            touchScale.snapTo(1f)
            launchAlpha.snapTo(1f)
            appear.snapTo(1f)
            line.addView(mark, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            line.addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            addView(line, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            addView(level, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            setOnClickListener { v ->
                val it = item ?: return@setOnClickListener
                feel(if (!it.isSwitch) Haptic.Do else if (it.isOn) Haptic.Off else Haptic.On)
                val opens = it.actions.firstOrNull()?.opens != false
                if (opens) launchRow(this) else releaseRow(this)
                onTap(it, v)
            }
            setOnLongClickListener { v ->
                val it = item ?: return@setOnLongClickListener false
                releaseRow(this)
                onHold(it, v)
                true
            }
        }

        fun syncColumn() {
            gravity = columnGravity(column)
            pivotX = anchorPivotX(width)
            sideMark()
            label.invalidate()
            invalidate()
        }

        /** The icon stands on the side the group is lined up to, so icons make a straight edge there. */
        private fun sideMark() {
            val to = if (column == RIGHT) 1 else 0
            if (line.indexOfChild(mark) != to) {
                line.removeView(mark)
                line.addView(mark, to)
            }
            val gap = theme?.let { it.em(it.tokens.appSize * MARK_GAP_EM).toInt() } ?: 0
            (mark.layoutParams as LayoutParams).apply {
                leftMargin = if (!alone && to == 1) gap else 0
                rightMargin = if (!alone && to == 0) gap else 0
            }
        }

        fun bind(item: SearchItem) {
            val sameItem = this.item?.id == item.id
            this.item = item
            mark.bind(item)
            refresh(animate = sameItem && isLaidOut && isShown)
        }

        /** The name, and how it is now when it says so (On, 54%, 3 to do). */
        fun refresh(animate: Boolean = isLaidOut && isShown) {
            val item = item ?: return
            level.bind(item.level.takeUnless { alone })
            mark.light(!item.isSwitch || item.isOn, animate)
            val detail = item.detail?.takeIf { item.isLive }.orEmpty()
            contentDescription = if (detail.isEmpty()) item.title else "${item.title}, $detail"
            val oldRowW = if (widthAnimating) boxWidth.value else width.toFloat()
            val changed = label.set(item.title, detail, animate)
            if (changed && animate && width > 0 && !alone) {
                val beside = if (mark.visibility == VISIBLE) line.width - label.width else 0
                val targetContentW = max(label.targetWidth + beside, if (level.visibility == VISIBLE) level.minimumWidth.toFloat() else 0f)
                val targetRowW = targetContentW + paddingLeft + paddingRight
                if (abs(targetRowW - oldRowW) > WIDTH_EPSILON) {
                    widthAnimating = true
                    boxWidth.snapTo(oldRowW)
                    boxWidth.animateTo(targetRowW, settings.spring(SettingsRegistry.CONTROL_MOTION))
                }
            }
        }

        override fun style(theme: Theme) {
            val t = theme.tokens
            val padY = rowEm(theme, rowPad(t)).toInt()
            val padX = if (alone) padY else rowEm(theme, t.padX).toInt()
            val radius = if (theme.isPill) Float.MAX_VALUE else rowEm(theme, t.radius)
            button.style(theme, theme.appStyle, radius)
            press.color = theme.pressed
            press.radius = radius
            val detailColor = Theme.withAlpha(button.foreground, Globals.Alpha.LIVE_DETAIL)
            label.style(theme, t.appSize, button.foreground, detailColor)
            label.visibility = if (alone) GONE else VISIBLE
            mark.visibility = if (shown.form.hasIcons) VISIBLE else GONE
            mark.style(theme.em(t.appSize * if (alone) ICON_EM else MARK_EM).toInt(), markColor(theme), theme.regular, if (shown.tint == IconTint.Own) theme else null)
            sideMark()
            // The bar curves with the row's own shape, or, where rows have none, like one itself.
            level.applyTheme(theme, if (theme.appStyle.hasShape) maxOf(radius - padX, radius * Globals.Space.INNER_ROUND) else radius)
            level.minimumWidth = theme.em(t.appSize * LEVEL_EM).toInt()
            (level.layoutParams as LayoutParams).topMargin = padY
            setPadding(padX, padY, padX, padY)
            widthAnimating = false
            refresh(animate = false)
            invalidate()
        }

        /** On a filled button every colour has to read on the fill, so the accent is the text's own. */
        private fun markColor(theme: Theme) = when (shown.tint) {
            IconTint.Ink, IconTint.Own -> if (theme.appStyle.isFilled) button.foreground else theme.text
            IconTint.Quiet -> if (theme.appStyle.isFilled) Theme.withAlpha(button.foreground, Globals.Alpha.LIVE_DETAIL) else theme.muted
            IconTint.Accent -> if (theme.appStyle.isFilled) button.foreground else theme.primary.ink
        }

        override fun setCarryHidden(hidden: Boolean) {
            if (carryHidden == hidden) return
            carryHidden = hidden
            applyTransform()
        }

        override fun setArrival(alpha: Float, rise: Float) {
            arrivalAlpha = alpha
            arrivalRise = rise
            applyTransform()
        }

        override fun beginAppear() {
            appear.snapTo(0f)
            appear.animateTo(1f, settings.spring(SettingsRegistry.MOVE_MOTION))
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            pivotX = anchorPivotX(w)
            pivotY = h * 0.5f
            if (!widthAnimating) boxWidth.snapTo(w.toFloat())
        }

        override fun verifyDrawable(who: Drawable): Boolean =
            who === button || who === press || super.verifyDrawable(who)

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            press.state = drawableState
            button.state = drawableState
        }

        override fun drawableHotspotChanged(x: Float, y: Float) {
            super.drawableHotspotChanged(x, y)
            press.setHotspot(x, y)
        }

        override fun jumpDrawablesToCurrentState() {
            super.jumpDrawablesToCurrentState()
            press.jumpToCurrentState()
            button.jumpToCurrentState()
        }

        override fun onDraw(canvas: Canvas) {
            val w = if (widthAnimating || label.isHoldingWidth) boxWidth.value.coerceIn(0f, width.toFloat()) else width.toFloat()
            val left = when (column) {
                0 -> 0
                1 -> ((width - w) * 0.5f).roundToInt()
                else -> (width - w).roundToInt()
            }
            val right = (left + w).roundToInt()
            button.setBounds(left, 0, right, height)
            press.setBounds(left, 0, right, height)
            button.draw(canvas)
            press.draw(canvas)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    removeCallbacks(ensureReleased)
                    slidOff = false
                    pressRow(this)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!slidOff && !inBounds(e.x, e.y)) {
                        slidOff = true
                        isPressed = false
                        cancelLongPress()
                        releaseRow(this)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(ensureReleased)
                    slidOff = false
                    releaseRow(this)
                }
                MotionEvent.ACTION_UP -> {
                    if (slidOff) {
                        slidOff = false
                        isPressed = false
                        return true
                    }
                    val wasPressed = isPressed
                    val handled = super.onTouchEvent(e)
                    if (!wasPressed) releaseRow(this) else post(ensureReleased)
                    return handled
                }
            }
            return super.onTouchEvent(e)
        }

        private fun inBounds(x: Float, y: Float): Boolean =
            x >= -touchSlop && x <= width + touchSlop && y >= -touchSlop && y <= height + touchSlop

        private fun applyTransform() {
            val a = appear.value.coerceIn(0f, 1f)
            val appearRise = (1f - a) * ENTER_RISE_DP * density
            val appearScale = ENTER_SCALE_FROM + (1f - ENTER_SCALE_FROM) * a
            translationX = gapShiftX.value + touchX.value + layoutShiftX.value
            translationY = gapShift.value + touchShift.value + layoutShift.value + appearRise + arrivalRise
            if (hints.value > 0f) this@GroupView.invalidate() // the name hint stands on the first row
            val s = touchScale.value * appearScale
            scaleX = s
            scaleY = s
            alpha = if (carryHidden) 0f else (launchAlpha.value.coerceIn(0f, 1f) * a * arrivalAlpha)
        }
    }

    /**
     * Draws a row's title and live status value on one baseline. When the live value changes
     * (*On*, *54%*, *3 to do*), only the changed characters roll through soft vertical edges while
     * unchanged parts and the title glide smoothly as the row makes room.
     */
    private inner class LiveLabel(context: Context) : View(context) {

        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val rollPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val fm = Paint.FontMetrics()
        private val gradMatrix = Matrix()
        private var detailShader: LinearGradient? = null
        private var detailBaseAlpha = OPAQUE

        private var title = ""
        private var detail = ""
        private var prevDetail = ""
        private var titleW = 0f
        private var sepW = 0f
        private var detailW = 0f
        private var startWidth = 0f
        private var holdWidth = 0f
        var targetWidth = 0f
            private set

        val isHoldingWidth: Boolean get() = abs(holdWidth - targetWidth) > WIDTH_EPSILON

        private val diff = ClockRoll.Diff()
        private var oldCharX = FloatArray(INITIAL_CHAR_CAP)
        private var newCharX = FloatArray(INITIAL_CHAR_CAP)
        private var rollSlots = 0
        private var rolling = false

        private val roll = Spring(ROLL_PRECISION) { invalidate() }.also {
            it.snapTo(1f)
            it.onRest = {
                if (rolling) {
                    rolling = false
                    trimAfterShrink()
                    invalidate()
                }
            }
        }

        fun style(theme: Theme, size: Float, titleColor: Int, detailColor: Int) {
            val px = theme.em(size)
            titlePaint.textSize = px
            titlePaint.typeface = theme.regular
            titlePaint.color = titleColor
            detailPaint.textSize = px
            detailPaint.typeface = theme.regular
            detailPaint.color = detailColor
            detailBaseAlpha = Color.alpha(detailColor)
            val rgb = detailColor and RGB_MASK
            val solid = rgb or OPAQUE_MASK
            detailShader = LinearGradient(
                0f, 0f, 0f, 1f,
                intArrayOf(rgb, solid, solid, rgb),
                floatArrayOf(0f, SOFT_EDGE, 1f - SOFT_EDGE, 1f),
                Shader.TileMode.CLAMP,
            )
            titlePaint.getFontMetrics(fm)
            sepW = detailPaint.measureText(DETAIL_SEPARATOR)
            measureMetrics()
            holdWidth = targetWidth
            rolling = false
            roll.snapTo(1f)
            requestLayout()
            invalidate()
        }

        /** Updates title and live detail. Returns true if the text changed. */
        fun set(newTitle: String, newDetail: String, animate: Boolean): Boolean {
            if (newTitle == title && newDetail == detail) return false
            val oldDetail = detail
            val oldTargetW = if (rolling) currentWidth() else targetWidth
            title = newTitle
            detail = newDetail
            measureMetrics()

            if (!animate || oldDetail == newDetail) {
                prevDetail = newDetail
                holdWidth = targetWidth
                rolling = false
                roll.snapTo(1f)
                requestLayout()
                invalidate()
                return true
            }

            prevDetail = oldDetail
            diff.compute(oldDetail, newDetail)
            oldCharX = measureCharOffsets(oldDetail, oldCharX)
            newCharX = measureCharOffsets(newDetail, newCharX)
            val oldCp = ClockRoll.codePointCount(oldDetail, diff.oldChangedStart, diff.oldChangedEnd)
            val newCp = ClockRoll.codePointCount(newDetail, diff.newChangedStart, diff.newChangedEnd)
            rollSlots = max(oldCp, newCp)
            startWidth = oldTargetW
            val needed = max(oldTargetW, targetWidth)
            val layoutNeeded = needed > holdWidth + WIDTH_EPSILON
            holdWidth = needed
            rolling = true
            roll.snapTo(0f)
            roll.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
            if (layoutNeeded || !isLaidOut) requestLayout()
            invalidate()
            return true
        }

        /** After shrinking finishes, trim measured width down to [targetWidth] in one layout pass. */
        fun trimAfterShrink() {
            if (rolling) return
            if (abs(holdWidth - targetWidth) > WIDTH_EPSILON) {
                holdWidth = targetWidth
                requestLayout()
            }
        }

        private fun measureMetrics() {
            titleW = if (title.isEmpty()) 0f else titlePaint.measureText(title)
            detailW = if (detail.isEmpty()) 0f else detailPaint.measureText(detail)
            targetWidth = titleW + if (detail.isEmpty()) 0f else sepW + detailW
        }

        private fun currentWidth(): Float =
            if (!rolling) targetWidth else ClockRoll.lerp(startWidth, targetWidth, roll.value.coerceIn(0f, 1.05f))

        private fun measureCharOffsets(text: String, reuse: FloatArray): FloatArray {
            val need = text.length + 1
            val out = if (reuse.size >= need) reuse else FloatArray(need)
            out[0] = 0f
            for (i in 1..text.length) out[i] = detailPaint.measureText(text, 0, i)
            return out
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = ceil(max(holdWidth, targetWidth)).toInt()
            val h = ceil(-fm.ascent + fm.descent).toInt()
            setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
        }

        override fun onDraw(canvas: Canvas) {
            val baseline = (height - fm.ascent - fm.descent) * 0.5f
            val curW = currentWidth()
            val contentLeft = when (column) {
                0 -> 0f
                1 -> (width - curW) * 0.5f
                else -> width - curW
            }
            if (title.isNotEmpty()) canvas.drawText(title, contentLeft, baseline, titlePaint)
            if (!rolling) {
                if (detail.isNotEmpty()) canvas.drawText(detail, contentLeft + titleW + sepW, baseline, detailPaint)
                return
            }

            val p = roll.value
            val detailLeft = contentLeft + titleW + sepW
            if (diff.prefix > 0) {
                canvas.drawText(detail, 0, diff.prefix, detailLeft, baseline, detailPaint)
            }
            if (diff.suffix > 0) {
                val oldSufX = oldCharX[diff.oldChangedEnd]
                val newSufX = newCharX[diff.newChangedEnd]
                canvas.drawText(detail, diff.newChangedEnd, detail.length, detailLeft + ClockRoll.lerp(oldSufX, newSufX, p), baseline, detailPaint)
            }

            val ascent = -fm.ascent
            val descent = max(fm.descent * BAND_DESCENT_SCALE, ascent * BAND_MIN_DESCENT)
            val bandTop = baseline - ascent * BAND_ASCENT_SCALE
            val bandH = (baseline + descent) - bandTop
            val rollDist = ascent * ROLL_TRAVEL_SHARE
            rollPaint.set(detailPaint)
            val shader = detailShader
            if (shader != null && bandH > 0f) {
                gradMatrix.setScale(1f, bandH)
                gradMatrix.postTranslate(0f, bandTop)
                shader.setLocalMatrix(gradMatrix)
                rollPaint.shader = shader
            }

            val oldStart = diff.oldChangedStart
            val oldEnd = diff.oldChangedEnd
            val newStart = diff.newChangedStart
            val newEnd = diff.newChangedEnd
            val oldCount = ClockRoll.codePointCount(prevDetail, oldStart, oldEnd)
            val newCount = ClockRoll.codePointCount(detail, newStart, newEnd)
            val oldMidLeft = oldCharX[oldStart]
            val oldMidRight = oldCharX[oldEnd]
            val newMidLeft = newCharX[newStart]
            val newMidRight = newCharX[newEnd]

            var idx = oldStart
            var ord = 0
            while (idx < oldEnd) {
                val step = Character.charCount(Character.codePointAt(prevDetail, idx))
                val lp = ClockRoll.charProgress(p, (rollSlots - 1 - ord).coerceAtLeast(0), rollSlots)
                val a = ClockRoll.outAlpha(lp)
                if (a > MIN_DRAW_ALPHA) {
                    val startX = oldCharX[idx]
                    val endX = if (oldCount == newCount) newCharX[codePointAt(detail, newStart, ord)]
                    else ClockRoll.mappedSlotX(ord, oldCount, newMidLeft, newMidRight)
                    val clamped = lp.coerceIn(0f, 1f)
                    rollPaint.alpha = (detailBaseAlpha * a).toInt()
                    canvas.drawText(prevDetail, idx, idx + step, detailLeft + ClockRoll.lerp(startX, endX, clamped), baseline - rollDist * clamped, rollPaint)
                }
                idx += step
                ord++
            }

            idx = newStart
            ord = 0
            while (idx < newEnd) {
                val step = Character.charCount(Character.codePointAt(detail, idx))
                val lp = ClockRoll.charProgress(p, (rollSlots - 1 - ord).coerceAtLeast(0), rollSlots)
                val a = ClockRoll.inAlpha(lp)
                if (a > MIN_DRAW_ALPHA) {
                    val endX = newCharX[idx]
                    val startX = if (oldCount == newCount) oldCharX[codePointAt(prevDetail, oldStart, ord)]
                    else ClockRoll.mappedSlotX(ord, newCount, oldMidLeft, oldMidRight)
                    rollPaint.alpha = (detailBaseAlpha * a).toInt()
                    canvas.drawText(detail, idx, idx + step, detailLeft + ClockRoll.lerp(startX, endX, lp), baseline + rollDist * (1f - lp), rollPaint)
                }
                idx += step
                ord++
            }
            rollPaint.shader = null
        }

        private fun codePointAt(text: String, start: Int, ordinal: Int): Int {
            var idx = start
            var left = ordinal
            while (left > 0 && idx < text.length) {
                idx += Character.charCount(Character.codePointAt(text, idx))
                left--
            }
            return idx
        }
    }

    private fun anchorPivotX(w: Int): Float = when (column) {
        0 -> 0f
        1 -> w * 0.5f
        else -> w.toFloat()
    }

    companion object {
        private const val PRECISION = 0.5f
        private const val SCALE_PRECISION = 0.0005f
        private const val PRECISION_ALPHA = 0.005f
        private const val ROLL_PRECISION = 0.001f

        /** What an unnamed group's name hint says in the editor (shown in capitals, like a name). */
        private const val NAME_HINT = "Name"
        private val NAME_HINT_SHOWN = NAME_HINT.uppercase()

        /** A level's bar is at least this many em of the row text wide, so a short name still gets a bar worth dragging. */
        private const val LEVEL_EM = 7f

        /** An icon's side in em of the row text: alone, and beside its name with this much between them. */
        private const val ICON_EM = 1.7f
        private const val MARK_EM = 1.1f
        private const val MARK_GAP_EM = 0.55f

        /** The [column] of a group lined up to the right. */
        private const val RIGHT = 2
        private const val DETAIL_SEPARATOR = "  "

        /** Touched row scale and subtle horizontal lean away from its anchor edge. */
        private const val PRESS_SCALE = 1.035f
        private const val PRESS_NUDGE_DP = 2.5f

        /** How far the nearest neighbour gives way when a row is touched (dp); farther rows fall off by 1/d. */
        private const val NEIGHBOR_PUSH_DP = 5f

        /** Non-tapped rows dim back to this alpha on app launch so the tapped name stays last. */
        private const val LAUNCH_OTHER_ALPHA = 0.32f
        private const val LAUNCH_RESET_MS = 450L

        /** Settle pop on a newly landed carried row and outward impulse (dp/s) on nearest neighbours. */
        private const val LAND_POP_SCALE = 1.03f
        private const val LAND_NUDGE_VELOCITY_DP = 320f
        private const val LAND_NUDGE_REACH = 3

        /** Motion language for added and removed rows, and post-unlock per-row cascade. */
        private const val ENTER_RISE_DP = 14f
        private const val ENTER_SCALE_FROM = 0.94f
        private const val EXIT_DRIFT_DP = 10f
        private const val GHOST_EXIT_SCALE = 0.92f
        private const val ROW_ARRIVE_DP = 10f
        private const val ARRIVE_ROW_LAG = 0.07f
        private const val ARRIVE_MAX_LAG_SHARE = 0.45f

        private const val MAX_GHOSTS = 6
        private const val MIN_GHOST_ALPHA = 0.05f
        private const val MIN_DRAW_ALPHA = 0.004f
        private const val FLIP_EPSILON = 0.5f
        private const val WIDTH_EPSILON = 0.5f
        private const val OPAQUE = 255
        private const val INITIAL_CHAR_CAP = 16
        private const val ROLL_TRAVEL_SHARE = 0.8f
        private const val SOFT_EDGE = 0.24f
        private const val BAND_ASCENT_SCALE = 1.15f
        private const val BAND_DESCENT_SCALE = 1.25f
        private const val BAND_MIN_DESCENT = 0.35f
        private const val RGB_MASK = 0x00FFFFFF
        private const val OPAQUE_MASK = -0x1000000

        /** Vertical give-way offset for child [index] when [pressedIndex] is touched (signed: up < 0, down > 0). */
        internal fun neighborPush(index: Int, pressedIndex: Int, maxPush: Float): Float {
            val d = abs(index - pressedIndex)
            if (d == 0) return 0f
            val dir = if (index < pressedIndex) -1f else 1f
            return dir * (maxPush / d)
        }

        /** Horizontal forward nudge for the touched row away from its screen edge (0 for centre). */
        internal fun rowNudgeX(column: Int, nudge: Float): Float = when (column) {
            0 -> nudge
            2 -> -nudge
            else -> 0f
        }

        /** Outward velocity impulse on neighbour [index] when a carried card lands at [landedIndex]. */
        internal fun landingNudgeVelocity(index: Int, landedIndex: Int, baseVelocity: Float): Float {
            val d = abs(index - landedIndex)
            if (d == 0 || d > LAND_NUDGE_REACH) return 0f
            val dir = if (index < landedIndex) -1f else 1f
            return dir * (baseVelocity / d)
        }

        /** Per-row arrival progress (0 … 1) for row [index] out of [count] given block progress [p]. */
        internal fun arrivalShare(p: Float, index: Int, count: Int): Float {
            if (count <= 1) return p.coerceIn(0f, 1f)
            val lag = minOf(ARRIVE_ROW_LAG, ARRIVE_MAX_LAG_SHARE / (count - 1))
            val span = 1f - lag * (count - 1)
            return ((p - index * lag) / span).coerceIn(0f, 1f)
        }
    }
}
