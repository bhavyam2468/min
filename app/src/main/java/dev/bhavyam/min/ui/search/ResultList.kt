package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.SearchEngine
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.columnGravity
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.common.styleLabel
import kotlin.math.abs

/**
 * Everything search found, stacked upwards from the field so the best is always nearest the thumb:
 * the top hit on its card, then each section under its small label (best section lowest, best row
 * lowest within it). With nothing typed it shows only what is pinned; with nothing found, nothing —
 * the place Enter will search is lit on the bar instead — unless there is nowhere to search, when
 * one quiet line says so.
 *
 * As the query changes, rows that stay glide to their new places and new ones fade in on one
 * spring; tapping "N more" unfolds newly revealed rows directly out of the section label; launching
 * a row brings it forward while siblings step back (and restores smoothly if min stays). Views are
 * pooled, so typing allocates nothing.
 */
@SuppressLint("ViewConstructor")
class ResultList(
    context: Context,
    private val settings: SettingsStore,
    private val listener: Listener,
) : BottomScrollView(context), Themed {

    /** Pictures of results (photos, documents), shared by every row. */
    private val thumbs = Thumbs(context, MinApp.of(context).background)

    interface Listener {
        /** A result was tapped; [view] is what was tapped. */
        fun tapped(item: SearchItem, view: View)

        /** One of [row]'s ways was tapped. */
        fun tappedAction(row: ResultRow, action: Int)

        fun longPressed(item: SearchItem, view: View): Boolean

        /** "N more" beside a section label was tapped. */
        fun expand(category: Category)

        /** The empty space above the results was tapped. */
        fun tappedOutside()
    }

    /** How a row should look right now: its verb, and whether its ways are open. */
    interface State {
        /** The query as the matcher reads it, for marking what matched. */
        val typed: String
        fun verbOf(item: SearchItem): String?
        fun isFocused(item: SearchItem): Boolean
        val selectedAction: Int
    }

    private inner class SectionHeader(context: Context) : TextView(context) {
        val press = PressDrawable(settings)
        var categoryId: String? = null
        var flipFrom = 0f
        var entering = false
        var enterIndex = 0
        var glideY = 0f
        var glideAlpha = 1f
        var launchRole = 0
        var launchLevel = 0f

        fun setExpandable(expandable: Boolean) {
            background = if (expandable) press else null
            if (!expandable) {
                isPressed = false
                press.jumpToCurrentState()
            }
        }

        fun applyTransform() {
            translationY = glideY
            val s = ResultRow.composeScale(1f, 0f, 0f, 0f, launchRole, launchLevel)
            scaleX = s
            scaleY = s
            alpha = ResultRow.composeAlpha(glideAlpha, launchRole, launchLevel)
        }

        fun resetState() {
            isPressed = false
            press.jumpToCurrentState()
            glideY = 0f
            glideAlpha = 1f
            launchRole = 0
            launchLevel = 0f
            applyTransform()
        }
    }

    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.BOTTOM
        clipChildren = false
        clipToPadding = false
        setOnClickListener { listener.tappedOutside() }
    }
    private val topRow = newRow(isTopHit = true)
    private val rows = ArrayList<ResultRow>()
    private val headers = ArrayList<SectionHeader>()
    private val desired = ArrayList<View>()
    private val nothing = TextView(context).apply { text = NOTHING }
    private var theme: Theme? = null
    private var column = 0
    private var sectionGap = 0

    /** Where each shown row or section header sat before the last change (key → px from viewport top). */
    private val before = HashMap<String, Float>()
    private var beforeTopId: String? = null
    private var flipPending = false
    private var enterRise = 0f
    private var maxRowGlide = 0f
    private var maxHeaderGlide = 0f
    private val flip = Spring(PRECISION, ::applyFlip)

    /** Section currently unfolding after the user tapped its "N more" label. */
    private var expandingCategory: String? = null
    private var expandingHeaderY = 0f
    private var lastQuery = ""

    /** Launch focus/recede spring: 0 rest … 1 chosen row forward and others back. */
    private var launchLevel = 0f
    private val launch = Spring(PRECISION) { p ->
        launchLevel = p
        applyLaunch()
    }.also {
        it.onRest = {
            if (launchLevel <= 0f) clearLaunchRoles()
        }
    }
    private val restoreLaunch = Runnable {
        launch.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    /** The row showing the top hit (what Enter acts on), if there is one. */
    val topHitRow: ResultRow? get() = topRow.takeIf { it.parent != null }

    init {
        clipChildren = false
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(restoreLaunch)
        super.onDetachedFromWindow()
    }

    /** Show [snapshot]. [animate]: glide from the previous results (false on open). */
    fun show(snapshot: SearchEngine.Snapshot, state: State, animate: Boolean) {
        val queryChanged = snapshot.query.normalized != lastQuery
        lastQuery = snapshot.query.normalized
        if (!animate || queryChanged) {
            if (!animate) expandingCategory = null
            clearLaunch()
        }
        remember(animate)
        desired.clear()
        var usedRows = 0
        var usedHeaders = 0
        // The list grows upwards: nearest the field (first) goes in last.
        val sections = snapshot.sections
        for (s in sections.indices.reversed()) {
            val section = sections[s]
            desired += header(usedHeaders++, section)
            for (i in section.items.indices.reversed()) desired += bindRow(usedRows++, section, i, state)
        }
        if (!snapshot.query.isEmpty) {
            val top = snapshot.top
            if (top == null || top in snapshot.offers) {
                if (sections.isEmpty() && snapshot.offers.isEmpty()) desired += nothing
            } else {
                topRow.sectionCategoryId = null
                topRow.bind(top, state.verbOf(top), state.isFocused(top), state.selectedAction, state.typed, heading = null)
                desired += topRow
            }
        }
        val sameChildren = list.childCount == desired.size && (0 until desired.size).all { list.getChildAt(it) === desired[it] }
        if (!sameChildren) {
            list.removeAllViews()
            for (i in desired.indices) list.addView(desired[i])
            flipPending = animate
            if (!animate) resetTransforms()
            anchorToBottom()
        } else if (animate) {
            // Same view slots, but items inside them may have reordered or swapped: animate without detach/attach.
            if (list.isLayoutRequested) flipPending = true else startFlip()
        } else {
            resetTransforms()
        }
    }

    /** Brings [chosen] forward while other rows step back; restores cleanly if min stays on screen. */
    private fun focusLaunch(chosen: ResultRow) {
        removeCallbacks(restoreLaunch)
        for (i in 0 until list.childCount) {
            when (val child = list.getChildAt(i)) {
                is ResultRow -> child.launchRole = if (child === chosen) 1 else -1
                is SectionHeader -> child.launchRole = -1
            }
        }
        launch.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        postDelayed(restoreLaunch, LAUNCH_RESTORE_DELAY_MS)
    }

    private fun applyLaunch() {
        for (i in 0 until list.childCount) {
            when (val child = list.getChildAt(i)) {
                is ResultRow -> {
                    child.launchLevel = launchLevel
                    child.applyTransform()
                }
                is SectionHeader -> {
                    child.launchLevel = launchLevel
                    child.applyTransform()
                }
            }
        }
    }

    private fun clearLaunchRoles() {
        for (i in 0 until list.childCount) {
            when (val child = list.getChildAt(i)) {
                is ResultRow -> {
                    child.launchRole = 0
                    child.launchLevel = 0f
                    child.applyTransform()
                }
                is SectionHeader -> {
                    child.launchRole = 0
                    child.launchLevel = 0f
                    child.applyTransform()
                }
            }
        }
    }

    private fun clearLaunch() {
        removeCallbacks(restoreLaunch)
        launch.snapTo(0f)
        clearLaunchRoles()
    }

    /** Notes where every shown row and section header is, so the next layout can glide them from there. */
    private fun remember(animate: Boolean) {
        before.clear()
        beforeTopId = if (topRow.parent != null) topRow.item?.id else null
        if (!animate) return
        for (i in 0 until list.childCount) {
            when (val child = list.getChildAt(i)) {
                is ResultRow -> child.item?.let { before[it.id] = child.top + child.glideY - scrollY }
                is SectionHeader -> child.categoryId?.let { before[HEADER_PREFIX + it] = child.top + child.glideY - scrollY }
            }
        }
    }

    private fun resetTransforms() {
        clearLaunch()
        flip.snapTo(0f)
        for (i in 0 until list.childCount) {
            when (val child = list.getChildAt(i)) {
                is ResultRow -> {
                    child.resetListTransform()
                    child.resetTouchState()
                }
                is SectionHeader -> child.resetState()
                else -> {
                    child.translationY = 0f
                    child.alpha = 1f
                    child.scaleX = 1f
                    child.scaleY = 1f
                }
            }
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (!flipPending) return
        flipPending = false
        startFlip()
    }

    private fun startFlip() {
        val count = list.childCount
        val expandCat = expandingCategory
        expandingCategory = null

        var expandLabelY = expandingHeaderY
        if (expandCat != null) {
            for (i in 0 until count) {
                val h = list.getChildAt(i) as? SectionHeader ?: continue
                if (h.categoryId == expandCat) {
                    expandLabelY = h.top + h.height / 2f - scrollY
                    break
                }
            }
        }

        var enterRank = 0
        var unfoldRank = 0
        var anyMoving = false
        // Newly unfolded rows stagger outward from the section label (top-to-bottom in the section).
        if (expandCat != null) {
            for (i in 0 until count) {
                val child = list.getChildAt(i) as? ResultRow ?: continue
                val id = child.item?.id
                if (id != null && child.sectionCategoryId == expandCat && before[id] == null) {
                    child.unfolding = true
                    child.entering = false
                    child.promoted = false
                    child.flipFrom = expandLabelY - (child.top - scrollY)
                    child.enterIndex = (unfoldRank++).coerceAtMost(MAX_STAGGER_INDEX)
                    anyMoving = true
                } else {
                    child.unfolding = false
                }
            }
        } else {
            for (i in 0 until count) {
                (list.getChildAt(i) as? ResultRow)?.unfolding = false
            }
        }

        // Walk from bottom (nearest the search bar) upwards so the best entering matches lead the cascade.
        for (i in count - 1 downTo 0) {
            when (val child = list.getChildAt(i)) {
                is ResultRow -> {
                    if (child.unfolding) continue
                    val id = child.item?.id
                    val was = id?.let { before[it] }
                    val rawDelta = if (was == null) 0f else was - (child.top - scrollY)
                    // When a section unfolds, allow existing rows to glide the full shift smoothly; otherwise cap far jumps.
                    val farJump = expandCat == null && was != null && abs(rawDelta) > maxRowGlide
                    child.entering = was == null || farJump
                    child.promoted = child === topRow && id != null && id != beforeTopId
                    child.flipFrom = if (child.entering) 0f else rawDelta
                    child.enterIndex = if (child.entering) (enterRank++).coerceAtMost(MAX_STAGGER_INDEX) else 0
                    if (child.entering || child.promoted || child.flipFrom != 0f) anyMoving = true
                }
                is SectionHeader -> {
                    val was = child.categoryId?.let { before[HEADER_PREFIX + it] }
                    val rawDelta = if (was == null) 0f else was - (child.top - scrollY)
                    val farJump = expandCat == null && was != null && abs(rawDelta) > maxHeaderGlide
                    child.entering = was == null || farJump
                    child.flipFrom = if (child.entering) 0f else rawDelta
                    child.enterIndex = if (child.entering) (enterRank++).coerceAtMost(MAX_STAGGER_INDEX) else 0
                    if (child.entering || child.flipFrom != 0f) anyMoving = true
                }
            }
        }
        if (!anyMoving) {
            flip.snapTo(0f)
            for (i in 0 until count) {
                when (val child = list.getChildAt(i)) {
                    is ResultRow -> {
                        child.glideY = 0f
                        child.glideScale = 1f
                        child.glideAlpha = 1f
                        child.applyTransform()
                    }
                    is SectionHeader -> {
                        child.glideY = 0f
                        child.glideAlpha = 1f
                        child.applyTransform()
                    }
                }
            }
            return
        }
        flip.snapTo(1f)
        flip.animateTo(0f, settings.spring(SettingsRegistry.RESULTS_MOTION))
    }

    /** [p]: 1 where rows were, 0 where they are. Runs every frame: walks the rows, allocates nothing. */
    private fun applyFlip(p: Float) {
        val raw = p.coerceIn(0f, 1f)
        val progress = 1f - raw
        for (i in 0 until list.childCount) {
            when (val child = list.getChildAt(i)) {
                is ResultRow -> {
                    when {
                        child.unfolding -> {
                            val local = stagger(progress, child.enterIndex)
                            child.glideY = child.flipFrom * (1f - local)
                            child.glideAlpha = local
                            child.glideScale = UNFOLD_SCALE_FROM + (1f - UNFOLD_SCALE_FROM) * local
                        }
                        child.entering -> {
                            val local = stagger(progress, child.enterIndex)
                            child.glideY = (1f - local) * enterRise
                            child.glideAlpha = if (child === topRow) TOP_ENTER_ALPHA + (1f - TOP_ENTER_ALPHA) * local else local
                            child.glideScale = ENTER_SCALE_FROM + (1f - ENTER_SCALE_FROM) * local
                        }
                        else -> {
                            child.glideY = child.flipFrom * p
                            child.glideAlpha = 1f
                            child.glideScale = if (child.promoted) PROMOTE_SCALE_FROM + (1f - PROMOTE_SCALE_FROM) * progress else 1f
                        }
                    }
                    child.applyTransform()
                }
                is SectionHeader -> {
                    if (child.entering) {
                        val local = stagger(progress, child.enterIndex)
                        child.glideY = (1f - local) * (enterRise * HEADER_RISE_FACTOR)
                        child.glideAlpha = local
                    } else {
                        child.glideY = child.flipFrom * p
                        child.glideAlpha = 1f
                    }
                    child.applyTransform()
                }
            }
        }
    }

    private fun bindRow(index: Int, section: SearchEngine.SectionSnapshot, i: Int, state: State): ResultRow {
        while (rows.size <= index) rows += newRow(isTopHit = false)
        val item = section.items[i]
        return rows[index].also {
            it.sectionCategoryId = section.category?.id
            it.isParted = i < section.items.lastIndex
            it.bind(item, state.verbOf(item), state.isFocused(item), state.selectedAction, state.typed, section.category?.label)
        }
    }

    private fun header(index: Int, section: SearchEngine.SectionSnapshot): SectionHeader {
        while (headers.size <= index) headers += newHeader()
        val label = headers[index]
        val category = section.category
        val hasMore = section.hidden > 0 && category != null
        label.categoryId = category?.id
        // A kind too far down to show rows of is only its label and how many there are, for a tap to unfold.
        val folded = section.items.isEmpty()
        label.text = if (hasMore) "${category?.label}  ·  ${section.hidden}${if (folded) "" else " more"}" else category?.label
        (label.layoutParams as? LinearLayout.LayoutParams)?.topMargin = if (folded) 0 else sectionGap
        label.tag = if (hasMore) category else null
        label.setExpandable(hasMore)
        return label
    }

    private fun newRow(isTopHit: Boolean) = ResultRow(context, settings, thumbs, isTopHit).apply {
        setOnClickListener { v ->
            item?.let {
                if (willActOnTap) {
                    rememberPhotoOrigin()
                    focusLaunch(this)
                }
                listener.tapped(it, v)
            }
        }
        setOnLongClickListener { v -> item?.let { listener.longPressed(it, v) } ?: false }
        onAction = { row, action ->
            row.rememberPhotoOrigin()
            focusLaunch(row)
            listener.tappedAction(row, action)
        }
        theme?.let { applyTheme(it, column) }
    }

    /** Always clickable, so a tap on a label never falls through to "tapped outside". */
    private fun newHeader() = SectionHeader(context).apply {
        setOnClickListener {
            val cat = tag as? Category ?: return@setOnClickListener
            expandingCategory = cat.id
            expandingHeaderY = top + height / 2f - scrollY
            feel(Haptic.Step)
            listener.expand(cat)
        }
        theme?.let { styleHeader(this, it) }
    }

    private fun styleHeader(header: SectionHeader, theme: Theme) {
        header.styleLabel(theme)
        header.gravity = columnGravity(column)
        val bleed = theme.dp(Globals.Space.RESULT_BLEED).toInt()
        val padY = theme.dp(Globals.Space.CAPTION_BOTTOM).toInt()
        header.setPadding(bleed, padY, bleed, padY)
        sectionGap = (theme.dp(Globals.Space.SECTION_GAP) - padY).toInt().coerceAtLeast(0)
        header.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = sectionGap
        }
        header.press.color = theme.pressed
        header.press.radius = theme.radiusInner
    }

    /** Results line up with the apps on home, in the current orientation. */
    override fun applyTheme(theme: Theme) {
        this.theme = theme
        enterRise = theme.dp(Globals.Motion.RESULTS_RISE)
        maxRowGlide = theme.dp(MAX_ROW_GLIDE_DP)
        maxHeaderGlide = theme.dp(MAX_HEADER_GLIDE_DP)
        val m = resources.displayMetrics
        column = theme.tokens.appsAt(m.widthPixels > m.heightPixels).column
        // Rows reach past the edge by their bleed, so their text (and the top hit's card) lines up with the bar.
        val bleed = theme.dp(Globals.Space.RESULT_BLEED).toInt()
        val edge = theme.dp(Globals.Space.EDGE).toInt() - bleed
        list.setPadding(edge, 0, edge, 0)
        setFadingEdgeLength(theme.em(FADE_EM).toInt())
        topRow.applyTheme(theme, column)
        topRow.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = theme.dp(Globals.Space.TOP_HIT_GAP).toInt()
            leftMargin = bleed
            rightMargin = bleed
        }
        rows.forEach { it.applyTheme(theme, column) }
        headers.forEach { styleHeader(it, theme) }
        nothing.style(theme, Globals.Type.RESULT, theme.muted)
        nothing.gravity = columnGravity(column)
        val gap = (theme.em(Globals.Space.RESULT_GAP) * theme.density).toInt()
        nothing.setPadding(bleed, gap, bleed, gap)
    }

    companion object {
        private const val PRECISION = 0.001f

        /** em: how far the rows fade as they scroll out of view. */
        private const val FADE_EM = 4f
        private const val NOTHING = "Nothing on this phone"
        private const val HEADER_PREFIX = "h:"
        private const val ENTER_SCALE_FROM = 0.96f
        private const val UNFOLD_SCALE_FROM = 0.94f
        private const val PROMOTE_SCALE_FROM = 0.96f
        private const val TOP_ENTER_ALPHA = 0.35f
        private const val HEADER_RISE_FACTOR = 0.6f
        private const val MAX_ROW_GLIDE_DP = 44f
        private const val MAX_HEADER_GLIDE_DP = 32f
        private const val STAGGER_STEP = 0.045f
        private const val MAX_STAGGER_INDEX = 5

        /** How long (ms) launch emphasis holds before restoring smoothly if min stays on screen. */
        private const val LAUNCH_RESTORE_DELAY_MS = 320L

        /** Maps global [progress] (0..1) into a staggered 0..1 curve for entering or unfolding item [index]. */
        internal fun stagger(progress: Float, index: Int): Float {
            if (index <= 0) return progress.coerceIn(0f, 1f)
            val delay = index * STAGGER_STEP
            return ((progress - delay) / (1f - delay)).coerceIn(0f, 1f)
        }
    }
}
