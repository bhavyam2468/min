package dev.bhavyam.min.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.Action
import dev.bhavyam.min.settings.Choice
import dev.bhavyam.min.settings.Custom
import dev.bhavyam.min.settings.Feel
import dev.bhavyam.min.settings.Permission
import dev.bhavyam.min.settings.Section
import dev.bhavyam.min.settings.SettingItem
import dev.bhavyam.min.settings.SettingsHost
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.settings.Shelf
import dev.bhavyam.min.settings.Text
import dev.bhavyam.min.settings.Toggle
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Backdrop
import dev.bhavyam.min.ui.common.FilterField
import dev.bhavyam.min.ui.common.IconButton
import dev.bhavyam.min.ui.common.IconView
import dev.bhavyam.min.ui.common.MaxWidthLayout
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.common.styleLabel

/**
 * The settings overlay, built entirely from [shelves]: a header with a back arrow, a search field
 * (same matcher as everywhere), then the index — a card per shelf (Look, Search, More) under its
 * caption, a line per page. Each page opens on its own, so no screen is a long scroll;
 * typing searches every page at once. It fades and slides in over home on a spring, pages slide
 * sideways, and back retraces both.
 */
@SuppressLint("ViewConstructor")
class SettingsView(
    context: Context,
    private val settings: SettingsStore,
    backdrop: Backdrop,
    shelves: List<Shelf>,
    private val host: SettingsHost,
    private val onClose: () -> Unit,
) : FrameLayout(context), Themed {

    private val backdrop = backdrop.claim()
    private val back = IconButton(context, Icons.back, settings, "Back").apply { setOnClickListener { back() } }
    private val title = TextView(context)
    private val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(back)
        addView(title)
    }
    private val search = FilterField(context, "Search settings") { filter(it) }

    /** One rendered section: its label, and its groups (caption, card, rows). */
    private class SectionViews(val title: String, val label: TextView, val groups: List<GroupViews>)
    private class GroupViews(val caption: TextView?, val card: LinearLayout, val rows: List<SettingRow>)

    /** A line of the index: a section's icon and name, and a chevron. */
    private class PageRow(val icon: IconView, val title: TextView, val chevron: IconView, val row: LinearLayout)

    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sectionViews: List<SectionViews>
    private val index = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val shelfCaptions = ArrayList<TextView>()
    private val shelfCards = ArrayList<LinearLayout>()
    private val pageRows = ArrayList<PageRow>()
    private val indexPress = ArrayList<PressDrawable>()

    /** The open page (an index into [sectionViews]), or -1 for the index. */
    private var page = -1

    /** Pages slide in from the side they lead to: 1 → 0 as the new one settles. */
    private var slideFrom = 0f
    private val slide = Spring(PRECISION) { p ->
        scroll.translationX = p * slideFrom
        scroll.alpha = 1f - p.coerceIn(0f, 1f)
    }
    private val scroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        isFillViewport = true
        addView(list)
    }

    private val spring = Spring(PRECISION) { p ->
        alpha = p.coerceIn(0f, 1f)
        this.backdrop.set(p)
        translationY = (1f - p) * Globals.Motion.OVERLAY_SLIDE * resources.displayMetrics.density
        if (p <= 0f && !isOpen) {
            visibility = GONE
            search.set("") // next time starts fresh
            showPage(-1)
        }
    }

    var isOpen = false
        private set

    /**
     * The latest theme while settings is hidden. The home editor pushes a theme on every touch
     * frame; restyling ~40 hidden rows each time would be wasted work, so it is applied once, on open.
     */
    private var pendingTheme: Theme? = null

    init {
        visibility = GONE
        isClickable = true // nothing underneath reacts while settings is up
        list.addView(index, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val sections = shelves.flatMap { it.sections }
        for (shelf in shelves) {
            val caption = TextView(context).apply { text = shelf.title }.also(shelfCaptions::add)
            val card = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }.also(shelfCards::add)
            index.addView(caption)
            index.addView(card, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            for (section in shelf.sections) card.addView(pageRow(sections.indexOf(section), section).row)
        }
        sectionViews = sections.map { section ->
            val label = TextView(context).apply { text = section.title }
            list.addView(label)
            val groups = section.groups.map { group ->
                val caption = group.title?.let { TextView(context).apply { text = it }.also(list::addView) }
                val card = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                val keys = listOfNotNull(section.title, group.title)
                val rows = group.items.map { item ->
                    when (item) {
                        is Toggle -> SettingRow.ToggleRow(context, item, keys, settings)
                        is Choice -> if (item === SettingsRegistry.HAPTICS) {
                            SettingRow.HapticRow(context, item, keys, settings)
                        } else {
                            SettingRow.ChoiceRow(context, item, keys, settings)
                        }
                        is Feel -> SettingRow.FeelRow(context, item, keys, settings)
                        is Action -> SettingRow.ActionRow(context, item, keys, settings, host)
                        is Permission -> SettingRow.PermissionRow(context, item, keys, settings, host)
                        is Custom -> SettingRow.CustomRow(context, item, keys, settings)
                        is Text -> SettingRow.TextRow(context, item, keys, settings)
                    }.also { card.addView(it, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
                }
                list.addView(card, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                GroupViews(caption, card, rows)
            }
            SectionViews(section.title, label, groups)
        }

        column.apply {
            addView(header)
            addView(search, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        addView(MaxWidthLayout(context, Globals.Space.CONTENT_MAX_WIDTH).apply { addView(column) })

        setOnApplyWindowInsetsListener { _, insets ->
            val p = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            setPadding(p.left, p.top, p.right, p.bottom)
            insets
        }
        showPage(-1)
    }

    /** A line of the index for [section] (page [i]). */
    private fun pageRow(i: Int, section: Section): PageRow {
        val title = TextView(context).apply { text = section.title }
        val icon = IconView(context, section.icon, Globals.Space.ICON, muted = false)
        val chevron = IconView(context, Icons.chevron, Globals.Space.ICON, muted = true)
        val press = PressDrawable(settings).also(indexPress::add)
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = press
            isClickable = true
            setOnClickListener {
                feel(Haptic.Do)
                showPage(i, animate = true)
            }
            addView(icon)
            addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(chevron)
        }
        return PageRow(icon, title, chevron, row).also(pageRows::add)
    }

    /** Back within settings: from a page (or a search) to the index, from the index out. */
    fun back() {
        when {
            search.query.isNotEmpty() -> {
                feel(Haptic.Step)
                search.set("")
            }
            page >= 0 -> {
                feel(Haptic.Step)
                showPage(-1, animate = true)
            }
            else -> onClose()
        }
    }

    /** Show the section at [i] on its own, or the index for -1. Pages slide in from where they lead. */
    private fun showPage(i: Int, animate: Boolean = false) {
        val forward = i > page || i >= 0 && page < 0
        page = i
        title.text = if (i < 0) TITLE else sectionViews[i].title
        filter(search.query)
        scroll.scrollTo(0, 0)
        if (animate) {
            slideFrom = (if (forward) 1f else -1f) * Globals.Motion.OVERLAY_SLIDE * resources.displayMetrics.density
            slide.snapTo(1f)
            slide.animateTo(0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
        } else {
            slide.snapTo(0f)
        }
    }

    /** A conversation grows out of one of its lines ([p] 0 … 1): the page fades away behind it. */
    fun giveWay(p: Float) {
        column.alpha = 1f - p
    }

    /** Slide in, showing only what matches [filter] (empty: everything). */
    fun open(filter: String = "") {
        val wasOpen = isOpen
        search.set(filter)
        isOpen = true
        visibility = VISIBLE
        pendingTheme?.let(::applyTheme)
        refresh()
        spring.animateTo(1f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
        if (!wasOpen) feel(Haptic.Open)
    }

    fun close() {
        val wasOpen = isOpen
        isOpen = false
        search.leave()
        spring.animateTo(0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
        if (wasOpen) feel(Haptic.Close)
    }

    /** Closed at once (the launcher went to the background). */
    fun reset() {
        isOpen = false
        search.leave()
        spring.snapTo(0f)
    }

    /** A setting changed (here, over adb, anywhere): re-read just its row. */
    fun settingChanged(item: SettingItem) = forEachRow { if (it.item === item) it.refresh() }

    /** Re-read every value (changed by adb, a permission dialog, an install…). */
    fun refresh() {
        forEachRow(SettingRow::refresh)
        filter(search.query) // what a page needs to show may have changed with it
    }

    private inline fun forEachRow(action: (SettingRow) -> Unit) {
        for (s in sectionViews) for (g in s.groups) for (r in g.rows) action(r)
    }

    /**
     * What shows: with something typed, every matching row of every page, each under its section's
     * label; otherwise the index, or the open page alone (its name is in the header) without the rows it has no need of.
     */
    private fun filter(query: String) {
        val searching = query.isNotEmpty()
        index.visibility = if (searching || page >= 0) View.GONE else View.VISIBLE
        for ((i, s) in sectionViews.withIndex()) {
            if (!searching && i != page) {
                s.label.visibility = View.GONE
                s.groups.forEach { g ->
                    g.card.visibility = View.GONE
                    g.caption?.visibility = View.GONE
                }
                continue
            }
            var sectionVisible = false
            for (g in s.groups) {
                var groupVisible = false
                for (r in g.rows) {
                    val match = if (searching) r.matches(query) else r.isNeeded
                    r.visibility = if (match) View.VISIBLE else View.GONE
                    groupVisible = groupVisible || match
                }
                g.card.visibility = if (groupVisible) View.VISIBLE else View.GONE
                g.caption?.visibility = g.card.visibility
                sectionVisible = sectionVisible || groupVisible
            }
            s.label.visibility = if (sectionVisible && searching) View.VISIBLE else View.GONE
        }
    }

    override fun applyTheme(theme: Theme) {
        if (visibility == GONE) {
            pendingTheme = theme
            return
        }
        pendingTheme = null
        setBackgroundColor(Theme.withAlpha(theme.bg, Globals.Alpha.BACKDROP_SCRIM))
        back.applyTheme(theme)
        title.style(theme, Globals.Type.TITLE, strong = true)
        search.applyTheme(theme)
        val edge = theme.dp(Globals.Space.EDGE).toInt()
        header.minimumHeight = theme.dp(Globals.Space.HEADER).toInt()
        // Pull the back button out by its touch padding so the arrow itself lines up with the edge.
        header.setPadding(edge - theme.dp((Globals.Space.ICON_BUTTON - Globals.Space.ICON) / 2).toInt(), 0, edge, 0)
        val searchGap = theme.dp(Globals.Space.SETTINGS_SEARCH_GAP).toInt()
        (search.layoutParams as MarginLayoutParams).setMargins(edge, searchGap, edge, searchGap)
        list.setPadding(edge, 0, edge, edge * 2)
        val cardPad = theme.em(CARD_PADDING_EM).toInt()
        val textInset = cardPad + SettingRow.paddingX(theme) // labels line up with the row text
        for (caption in shelfCaptions) {
            caption.styleLabel(theme)
            caption.setPadding(textInset, theme.dp(Globals.Space.SECTION_TOP).toInt(), 0, theme.dp(Globals.Space.SECTION_BOTTOM).toInt())
        }
        for (card in shelfCards) {
            card.background = GradientDrawable().apply {
                setColor(theme.glass)
                cornerRadius = theme.radiusSurface
            }
            card.setPadding(cardPad, cardPad, cardPad, cardPad)
        }
        val rowPadX = SettingRow.paddingX(theme)
        val rowPadY = theme.em(theme.tokens.padY * INDEX_PAD_Y).toInt()
        for (r in pageRows) {
            r.title.style(theme, Globals.Type.ROW)
            r.icon.applyTheme(theme)
            r.title.setPadding(theme.dp(Globals.Space.CONTROL_GAP).toInt(), 0, 0, 0)
            r.chevron.applyTheme(theme)
            r.row.minimumHeight = theme.dp(Globals.Space.ROW_MIN).toInt()
            r.row.setPadding(rowPadX, rowPadY, rowPadX, rowPadY)
        }
        for (press in indexPress) {
            press.color = theme.pressed
            press.radius = theme.radiusInner
        }
        for (s in sectionViews) {
            s.label.styleLabel(theme)
            s.label.setPadding(textInset, theme.dp(Globals.Space.SECTION_TOP).toInt(), 0, theme.dp(Globals.Space.SECTION_BOTTOM).toInt())
            for ((i, g) in s.groups.withIndex()) {
                (g.card.layoutParams as MarginLayoutParams).topMargin = if (g.caption == null) theme.dp(Globals.Space.GROUP_GAP).toInt() else 0
                g.caption?.let {
                    it.styleLabel(theme)
                    it.setPadding(textInset, theme.dp(Globals.Space.SECTION_TOP).toInt(), 0, theme.dp(Globals.Space.SECTION_BOTTOM).toInt())
                }
                g.card.background = GradientDrawable().apply {
                    setColor(theme.glass)
                    cornerRadius = theme.radiusSurface
                }
                g.card.setPadding(cardPad, cardPad, cardPad, cardPad)
                g.rows.forEach { it.applyTheme(theme) }
            }
        }
    }

    private companion object {
        const val PRECISION = 0.001f
        const val CARD_PADDING_EM = 0.3f
        const val INDEX_PAD_Y = 0.6f
        const val TITLE = "Settings"
    }
}
