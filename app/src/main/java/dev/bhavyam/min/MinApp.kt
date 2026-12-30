package dev.bhavyam.min

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import dev.bhavyam.min.about.About
import dev.bhavyam.min.about.Author
import dev.bhavyam.min.apps.AppIndex
import dev.bhavyam.min.chat.ChatModel
import dev.bhavyam.min.chat.Chats
import dev.bhavyam.min.clock.Weather
import dev.bhavyam.min.core.MODULES
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.core.Viewer
import dev.bhavyam.min.groups.HomeGroups
import dev.bhavyam.min.haptics.Haptics
import dev.bhavyam.min.icons.AppIcons
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.music.LyricsSource
import dev.bhavyam.min.music.NowPlaying
import dev.bhavyam.min.music.PlayerBackend
import dev.bhavyam.min.names.Names
import dev.bhavyam.min.names.NamesProvider
import dev.bhavyam.min.search.AppsProvider
import dev.bhavyam.min.search.IdList
import dev.bhavyam.min.search.SearchEngine
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.search.Usage
import dev.bhavyam.min.search.UsageStore
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.Section
import dev.bhavyam.min.settings.SettingItem
import dev.bhavyam.min.settings.SettingsProvider
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.settings.Shelf
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.signals.Signals
import dev.bhavyam.min.tasks.Tasks
import dev.bhavyam.min.tasks.TasksProvider
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.MusicLook
import dev.bhavyam.min.theme.SavedDesigns
import dev.bhavyam.min.theme.ThemeStore
import dev.bhavyam.min.theme.Wallpaper
import dev.bhavyam.min.theme.WallpaperSync
import dev.bhavyam.min.ui.widgets.ItemWidget
import dev.bhavyam.min.widgets.OwnWidget
import dev.bhavyam.min.widgets.PhoneWidgets
import dev.bhavyam.min.widgets.Pick
import dev.bhavyam.min.updates.Updates
import dev.bhavyam.min.widgets.WidgetPage
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Process-wide state: data that outlives the activity and that the adb receiver can reach. */
class MinApp : Application(), ModuleHost, Viewer {

    override lateinit var settings: SettingsStore
        private set
    lateinit var haptics: Haptics
        private set
    lateinit var theme: ThemeStore
        private set
    lateinit var groups: HomeGroups
        private set
    lateinit var wallpaper: Wallpaper
        private set
    lateinit var wallpaperSync: WallpaperSync
        private set
    lateinit var musicLook: MusicLook
        private set
    override lateinit var nowPlaying: NowPlaying
        private set
    override var player: PlayerBackend? = null
        private set
    override var lyrics: LyricsSource? = null
        private set
    lateinit var names: Names
        private set
    /** What the empty search shows, and what the user hid from search. */
    lateinit var pins: IdList
        private set
    lateinit var hidden: IdList
        private set
    override lateinit var tasks: Tasks
        private set
    /** Conversations with the AI. */
    lateinit var chats: Chats
        private set
    /** The home designs the user saved. */
    lateinit var designs: SavedDesigns
        private set

    /** What is going on, for home's corner. */
    override val signals = Signals()

    /** What is on the widgets page, and the apps' widgets it holds. */
    lateinit var widgetPage: WidgetPage
        private set
    lateinit var phoneWidgets: PhoneWidgets
        private set
    /** Any search result as a card there. */
    lateinit var itemWidget: ItemWidget
        private set
    lateinit var weather: Weather
        private set
    lateinit var appIcons: AppIcons
        private set
    /** min has never been opened, or was left before a home to start from was chosen. */
    var isNew = false
        private set

    /** New versions of min. */
    lateinit var updates: Updates
        private set
    override lateinit var apps: AppIndex
        private set
    lateinit var engine: SearchEngine
        private set

    /** Settings: the index's cards of pages, the core's and every module's (in module order, by [SourcePage]). */
    lateinit var shelves: List<Shelf>
        private set

    /** Every page of settings, in index order. */
    val sections: List<Section> get() = shelves.flatMap { it.sections }

    override val context: Context get() = this
    override lateinit var background: Executor
        private set
    /** Dedicated single-thread worker for live search so heavy background indexing never stalls typing. */
    lateinit var searchExecutor: Executor
        private set
    override lateinit var main: Handler
        private set

    private val providers = ArrayList<Pair<Int, SearchProvider>>()
    private val moduleSections = ArrayList<Triple<Int, SourcePage, List<Group>>>()
    private val plugins = ArrayList<Pair<Int, SettingItem>>()
    private val moduleWidgets = ArrayList<OwnWidget>()
    private val searchListeners = ArrayList<() -> Unit>()
    private val appsListeners = ArrayList<() -> Unit>()
    private val permissionListeners = ArrayList<() -> Unit>()
    private var installing = 0

    /** The app's one preferences file; features keep their keys in it. */
    override val prefs: SharedPreferences get() = getSharedPreferences(PREFS, MODE_PRIVATE)

    /** The launcher activity while it exists. */
    var ui: LauncherUi? = null

    override fun onCreate() {
        super.onCreate()
        main = Handler(Looper.getMainLooper())
        background = Executors.newFixedThreadPool(BACKGROUND_THREADS)
        searchExecutor = Executors.newSingleThreadExecutor()
        // Known before anything else is kept: once it is new it stays so until a home is chosen.
        if (prefs.all.isEmpty()) prefs.edit().putBoolean(NEW, true).apply()
        isNew = prefs.getBoolean(NEW, false)
        settings = SettingsStore(prefs)
        haptics = Haptics(this, settings)
        theme = ThemeStore(prefs, resources, Fonts(assets))
        theme.appearanceLock = settings[SettingsRegistry.THEME_MODE]
        groups = HomeGroups(prefs).apply { turn(theme.wide) }
        designs = SavedDesigns(prefs)
        wallpaper = Wallpaper(this, background, main)
        wallpaperSync = WallpaperSync(this, wallpaper, theme, prefs, main) { settings.spring(SettingsRegistry.THEME_MOTION) }
        onPermissionsChanged(wallpaperSync::follow)
        nowPlaying = NowPlaying(this, background, main)
        onPermissionsChanged(nowPlaying::watch)
        musicLook = MusicLook(settings, nowPlaying, wallpaper, wallpaperSync, theme, prefs, background, main) {
            settings.spring(SettingsRegistry.FLOW_MOTION)
        }
        names = Names(prefs, filesDir)
        pins = IdList(prefs, "search_pins")
        hidden = IdList(prefs, "search_hidden")
        tasks = Tasks(prefs)
        chats = Chats(noBackupFilesDir, background, main)
        widgetPage = WidgetPage(prefs)
        phoneWidgets = PhoneWidgets(this, onGone = widgetPage::removePhone)
        itemWidget = ItemWidget(settings)
        apps = AppIndex(this, background, main)
        weather = Weather(prefs, background, main)
        appIcons = AppIcons(apps, background, main)
        updates = Updates(this, prefs, background, main)

        // Apps are the core's own source, always first; modules add theirs after it, in order.
        for (module in MODULES.sortedBy { it.order }) {
            installing = module.order
            module.install(this)
        }
        widgetPage.seedOnce(moduleWidgets)
        // Modules' settings share a page with the modules like them: plain rows on one card, then the groups with a name.
        val joined = moduleSections.groupBy({ it.second }, { it.first to it.third }).mapValues { (_, parts) ->
            val (plain, named) = parts.sortedBy { it.first }.flatMap { it.second }.partition { it.title == null }
            listOf(Group(null, plain.flatMap { it.items })).filter { it.items.isNotEmpty() } + named
        }
        val pluginItems = plugins.sortedBy { it.first }.map { it.second }
        shelves = SettingsRegistry.shelves(joined, Section(SettingsRegistry.PLUGINS, Icons.download, listOf(Group(null, pluginItems))), About.page(updates, Author(this, prefs, background, main)))
        val named = NamesProvider(names) { engine.find(it) }
        val sources = listOf(AppsProvider(apps), named, TasksProvider(tasks, settings)) + providers.sortedBy { it.first }.map { it.second } + SettingsProvider(sections, settings)
        engine = SearchEngine(sources, Usage(UsageStore(prefs)), { pins.ids }) {
            val rows = SettingsRegistry.ROWS.options[settings[SettingsRegistry.ROWS]].toInt()
            SearchEngine.Rules(rows, settings[SettingsRegistry.TYPOS], settings[SettingsRegistry.LEARN], hidden.ids) { settings[SettingsRegistry.USUAL] && it !in groups }
        }

        // A setting may switch a source off or change how results are ranked.
        settings.addListener { item ->
            if (item === SettingsRegistry.THEME_MODE) theme.appearanceLock = settings[SettingsRegistry.THEME_MODE]
            refreshSearch()
        }
        names.addListener(::refreshSearch)
        pins.addListener(::refreshSearch)
        hidden.addListener(::refreshSearch)
        tasks.addListener(::refreshSearch)
        apps.addListener {
            groups.seedOnce(apps.apps)
            for (i in appsListeners.indices) appsListeners[i]()
            refreshSearch()
        }
    }

    /** A home to start from was chosen: the welcome is over for good. */
    fun welcomed() {
        isNew = false
        prefs.edit().putBoolean(NEW, false).apply()
    }

    /** The phone was turned: home has a look of its own each way up. False if it was that way up already. */
    fun turn(wide: Boolean): Boolean {
        if (!theme.turn(wide)) return false
        groups.turn(wide)
        musicLook.turned()
        return true
    }

    // ------------------------------------------------------------------ ModuleHost

    override fun searchProvider(provider: SearchProvider) {
        providers += installing to provider
    }

    override fun settingsSection(page: SourcePage, vararg groups: Group) {
        moduleSections += Triple(installing, page, groups.asList())
    }

    override fun plugin(item: SettingItem) {
        plugins += installing to item
    }

    override fun chatModel(model: ChatModel) {
        chats.model = model
    }

    override fun registerPlayer(backend: PlayerBackend) {
        player = backend
        nowPlaying.setBackend(backend)
        backend.keepWarm(false)
    }

    override fun registerLyrics(source: LyricsSource) {
        lyrics = source
    }

    override fun widget(widget: OwnWidget) {
        moduleWidgets += widget
    }

    /** The kinds of widget min draws itself. */
    val ownWidgets: List<OwnWidget> get() = moduleWidgets + itemWidget

    /** min's own widgets to add: the modules', then a card for everything live, what is dragged or switched right there first. */
    fun ownPicks(): List<Pick> = moduleWidgets.map { Pick.Own(it) } + engine.live.sortedBy(ItemWidget::rank).map(itemWidget::pick)

    /** Runs even with nothing typed: what is pinned to the empty search, and home, show how live things are. */
    override fun refreshSearch() {
        if (!::engine.isInitialized) return
        searchExecutor.execute {
            engine.refresh()
            main.post(notifySearch)
        }
    }

    private val notifySearch = Runnable { for (i in searchListeners.indices) searchListeners[i]() }

    override fun onAppsChanged(action: () -> Unit) {
        appsListeners += action
    }

    override fun onPermissionsChanged(action: () -> Unit) {
        permissionListeners += action
    }

    override fun ask(permission: String) {
        ui?.requestPermission(permission)
    }

    /** The screen is told when search results (or how live things are) changed underneath it. */
    fun addSearchListener(listener: () -> Unit) {
        searchListeners += listener
    }

    fun removeSearchListener(listener: () -> Unit) {
        searchListeners -= listener
    }

    /** The user came back from a permission prompt or the app's settings page. */
    fun permissionsChanged() {
        for (i in permissionListeners.indices) permissionListeners[i]()
    }

    /** A photo is shown here (while the launcher is up); anything else opens in the app the phone picks. */
    override fun view(source: View?, uri: Uri, mime: String, title: String): Boolean =
        mime.startsWith(IMAGE) && ui?.showPhoto(uri) != null

    /** Every setting adb can read and write: toggles, choices and the feel, core and modules alike. */
    val settingValues: List<SettingItem> get() = SettingsRegistry.valuesOf(sections)

    companion object {
        private const val PREFS = "min"
        private const val NEW = "new"
        private const val IMAGE = "image/"
        private const val BACKGROUND_THREADS = 3

        fun of(context: Context) = context.applicationContext as MinApp
    }
}
