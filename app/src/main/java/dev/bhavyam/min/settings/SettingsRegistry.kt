package dev.bhavyam.min.settings

import dev.bhavyam.min.Globals.Motion
import dev.bhavyam.min.icons.Icons

/**
 * The core's settings, as data. To add a setting, declare it here and put it in a [Section]; a
 * feature's own settings live in its module (see `ModuleHost.settingsSection`). Storage, the
 * settings screen, settings search and adb `get_setting` / `set_setting` read them all alike.
 */
object SettingsRegistry {

    val STATUS_BAR = Toggle("status_bar", "Status bar", null, true)

    /** How apps open and close: index into [Globals.Motion.OPENING_BLUR] / [Globals.Motion.OPENING_ZOOM]. */
    val OPENING = Choice("opening", "Blur as apps open", null, listOf("Off", "Soft", "Deep"), 2)

    val STUDIO = Action("studio", "Customise home", null) { it.openStudio() }

    val MUSIC_MODE = Toggle("music_mode", "Music mode", "Album cover and lyrics on home", false)
    val MUSIC_ADAPTIVE = Toggle("music_adaptive", "On while music plays", null, false)
    /** Hard appearance lock: 0 Automatic (wallpaper/album art decides) · 1 Dark · 2 Light. */
    val THEME_MODE = Choice("theme_mode", "Appearance", null, listOf("Automatic", "Dark", "Light"), 0)

    /** The icon in home's top corner: index into [CORNER_OFF], [CORNER_MUSIC], or everything. */
    val CORNER = Choice("corner_icon", "Corner icon", "Calls, the flashlight, hotspot, a new notification…", listOf("Off", "Music Mode only", "Everything"), 2)
    const val CORNER_OFF = 0
    const val CORNER_MUSIC = 1

    val WIDGETS = Toggle("widgets_page", "Widgets page", "Slide home up to reach it", true)
    val WIDGET_COLOURS = Toggle("widget_colours", "Widgets in min's colours", null, true)

    val FEEL = Feel("feel", "Feel")

    /** Moments with a feel of their own if the user gives them one; until then each follows [FEEL]. */
    val FEEL_SEARCH = Feel("feel_search", "Search", FEEL)
    val FEEL_WIDGETS = Feel("feel_widgets", "Widgets", FEEL)
    val FEEL_APPS = Feel("feel_apps", "Apps", FEEL)
    val FEEL_UNLOCK = Feel("feel_unlock", "Unlock", FEEL)
    val FEEL_MOVING = Feel("feel_moving", "Moving", FEEL)
    val MOMENTS = listOf(FEEL_SEARCH, FEEL_WIDGETS, FEEL_APPS, FEEL_UNLOCK, FEEL_MOVING)

    /** What the finger feels: off, or one of [dev.bhavyam.min.haptics.HapticProfile]. */
    val HAPTICS = Choice("haptics", "Haptics", null, listOf("Off", "Crisp", "Deep", "Soft", "Dial", "Bouncy"), 1)

    /** How home arrives from the lock screen: index into [UNLOCK_OFF], [UNLOCK_FADE], [UNLOCK_WASH]. */
    val UNLOCK = Choice("unlock", "Unlocking", null, listOf("Off", "Fade", "Wash"), 2)
    const val UNLOCK_OFF = 0
    const val UNLOCK_FADE = 1
    const val UNLOCK_WASH = 2

    /** What search shows as it opens: index into [OPENS_EMPTY], [OPENS_RECENT], [OPENS_LAST]. */
    val SEARCH_OPENS = Choice("search_opens", "Opens", null, listOf("Empty", "Last for 5 min", "Last search"), 1)
    const val OPENS_EMPTY = 0
    const val OPENS_RECENT = 1
    const val OPENS_LAST = 2
    val USUAL = Toggle("search_usual", "Suggest what you usually open", null, true)
    val OFFER_PASTE = Toggle("offer_paste", "Offer to paste", "What you copied in the last 2 minutes", true)
    val SEARCH_MIN = Toggle("search_min", "min's own settings", null, true)
    val SEARCH_TASKS = Toggle("search_tasks", "Tasks", "Type “task …” to write one", true)
    val TYPOS = Toggle("search_typos", "Forgive a typo", "“chtgpt” still finds ChatGPT", true)
    val LEARN = Toggle("search_learn", "Learn from what you pick", null, true)
    val FORGET = Action("forget_search", "Forget what search learned", null) { it.forgetSearchHistory() }
    val UNHIDE = Action("unhide", "Show what you hid", "Hold a result to hide it; its whole name still finds it") { it.unhideResults() }
    val ICONS = Toggle("search_icons", "Icons", null, true)
    val COMPLETE = Toggle("search_complete", "Finish the name", null, true)
    val ROWS = Choice("search_rows", "Results of each kind", null, listOf("1", "3", "5", "8"), 1)

    val TELL_UPDATES = Toggle("tell_updates", "Tell me about new versions", "Asks GitHub once a day", true)

    val SEARCH_MOTION = MotionSetting(Motion.SEARCH_STIFFNESS, Motion.SEARCH_BOUNCE, FEEL_SEARCH, Motion.STILL_PLAY)
    val RESULTS_MOTION = MotionSetting(Motion.RESULTS_STIFFNESS, Motion.RESULTS_BOUNCE, FEEL_SEARCH)
    val POPUP_MOTION = MotionSetting(Motion.POPUP_STIFFNESS, Motion.POPUP_BOUNCE, FEEL)
    val OVERLAY_MOTION = MotionSetting(Motion.OVERLAY_STIFFNESS, Motion.OVERLAY_BOUNCE, FEEL)
    val BLUR_MOTION = MotionSetting(Motion.BLUR_STIFFNESS, Motion.BLUR_BOUNCE, FEEL_APPS)
    val CONTROL_MOTION = MotionSetting(Motion.CONTROL_STIFFNESS, Motion.CONTROL_BOUNCE, FEEL)
    val THEME_MOTION = MotionSetting(Motion.THEME_STIFFNESS, Motion.THEME_BOUNCE, FEEL)
    val FLOW_MOTION = MotionSetting(Motion.FLOW_STIFFNESS, Motion.FLOW_BOUNCE, FEEL, Motion.STILL_PLAY)
    val MOVE_MOTION = MotionSetting(Motion.MOVE_STIFFNESS, Motion.MOVE_BOUNCE, FEEL_MOVING)
    val PAGE_MOTION = MotionSetting(Motion.PAGE_STIFFNESS, Motion.PAGE_BOUNCE, FEEL_WIDGETS, Motion.STILL_PLAY)
    val COAST_MOTION = MotionSetting(Motion.COAST_STIFFNESS, Motion.COAST_BOUNCE, FEEL_WIDGETS)
    val DRIFT_MOTION = MotionSetting(Motion.DRIFT_STIFFNESS, Motion.DRIFT_BOUNCE, FEEL_WIDGETS)
    val WELCOME_MOTION = MotionSetting(Motion.WELCOME_STIFFNESS, Motion.WELCOME_BOUNCE, FEEL)
    val FOCUS_MOTION = MotionSetting(Motion.FOCUS_STIFFNESS, Motion.FOCUS_BOUNCE, FEEL)
    val UNLOCK_MOTION = MotionSetting(Motion.UNLOCK_STIFFNESS, Motion.UNLOCK_BOUNCE, FEEL_UNLOCK)

    private val HOME_APP = Permission("home_app", "Make min your home", "The home button opens another launcher", Permissions.HOME, verb = "Choose")

    val HOME = Section("Home", Icons.home, listOf(Group(null, listOf(HOME_APP, STUDIO, THEME_MODE, STATUS_BAR, CORNER)), Group("Widgets", listOf(WIDGETS, WIDGET_COLOURS))))
    val MOTION = Section("Motion", Icons.vibrate, listOf(Group(null, listOf(FEEL)), Group(null, listOf(HAPTICS)), Group(null, listOf(OPENING, UNLOCK))))
    private val MUSIC = listOf(Group(null, listOf(MUSIC_MODE, MUSIC_ADAPTIVE)))
    val SEARCH = Section(
        "Search",
        Icons.search,
        listOf(
            Group(null, listOf(SEARCH_OPENS, USUAL, OFFER_PASTE)),
            Group("Also finds", listOf(SEARCH_MIN, SEARCH_TASKS)),
            Group("Results", listOf(COMPLETE, TYPOS, ROWS, ICONS)),
            Group("What it remembers", listOf(LEARN, FORGET, UNHIDE)),
        ),
    )

    /** The index's cards: how min looks, moves and plays; search, then what it looks through; and what adds to it, and what it is. [joined] is what modules put on each page. */
    fun shelves(joined: Map<SourcePage, List<Group>>, plugins: Section, about: Section): List<Shelf> {
        fun page(p: SourcePage, own: List<Group> = emptyList()) = Section(p.title, p.icon, own + joined[p].orEmpty())
        return listOf(
            Shelf("Look", listOf(HOME, MOTION, page(SourcePage.Music, MUSIC))),
            Shelf("Search", listOf(SEARCH, page(SourcePage.People), page(SourcePage.Phone), page(SourcePage.Answers), page(SourcePage.Web))),
            Shelf("More", listOf(page(SourcePage.Ai), plugins, about)),
        )
    }

    /** The page of add-ons modules offer (downloads, other apps' search). */
    const val PLUGINS = "Plugins"

    /** Settings with a plain value (toggles, choices, the feel, text) in [sections] — the ones adb can read and write. */
    fun valuesOf(sections: List<Section>): List<SettingItem> = sections.flatMap { s -> s.groups.flatMap { it.items } }
        .flatMap { if (it is Custom) it.holds else listOf(it) }
        .filter { it is Toggle || it is Choice || it is Feel || it is Text }
        .distinctBy { it.key }
}
