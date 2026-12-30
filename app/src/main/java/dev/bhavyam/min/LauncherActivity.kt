package dev.bhavyam.min

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.Patterns
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import dev.bhavyam.min.apps.AppEntry
import dev.bhavyam.min.chat.Chat
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.names.NamedItem
import dev.bhavyam.min.names.Names
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.Action
import dev.bhavyam.min.settings.Permissions
import dev.bhavyam.min.settings.SettingItem
import dev.bhavyam.min.settings.SettingsHost
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.signals.Signal
import dev.bhavyam.min.theme.DesignFile
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.Arrival
import dev.bhavyam.min.ui.LaunchBlur
import dev.bhavyam.min.ui.ShotCue
import dev.bhavyam.min.ui.WallpaperShot
import dev.bhavyam.min.ui.chat.ChatLayer
import dev.bhavyam.min.ui.common.Backdrop
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.home.CarryLayer
import dev.bhavyam.min.ui.home.HomeView
import dev.bhavyam.min.ui.home.Note
import dev.bhavyam.min.ui.home.NoteView
import dev.bhavyam.min.ui.popup.ContextPopup
import dev.bhavyam.min.ui.popup.ItemMenu
import dev.bhavyam.min.ui.popup.MenuOption
import dev.bhavyam.min.ui.viewer.LyricsViewer
import dev.bhavyam.min.ui.viewer.PhotoViewer
import dev.bhavyam.min.ui.search.SearchLayer
import dev.bhavyam.min.ui.settings.SettingsView
import dev.bhavyam.min.ui.studio.StudioView
import dev.bhavyam.min.ui.welcome.WelcomeView
import dev.bhavyam.min.ui.widgets.WidgetPicker
import dev.bhavyam.min.ui.widgets.WidgetsHost
import dev.bhavyam.min.ui.widgets.WidgetsLayer
import dev.bhavyam.min.updates.Updates
import dev.bhavyam.min.welcome.Template
import dev.bhavyam.min.widgets.Pick
import dev.bhavyam.min.widgets.What
import java.io.IOException

/**
 * The launcher window. It only assembles the layers (home, the widgets page and its picker, search,
 * settings, the home editor, popup, and the card being carried — in that z-order), wires them to the
 * app's data, and decides what back, home and leaving do.
 */
class LauncherActivity : Activity(), LauncherUi, SettingsHost, HomeView.Host, WidgetsHost, SearchLayer.Host, ItemMenu.Host, WelcomeView.Host {

    private lateinit var app: MinApp
    private lateinit var root: FrameLayout
    private lateinit var home: HomeView
    private lateinit var widgets: WidgetsLayer
    private lateinit var picker: WidgetPicker
    private lateinit var search: SearchLayer
    private lateinit var settingsView: SettingsView
    private lateinit var studio: StudioView
    private lateinit var popup: ContextPopup
    private lateinit var chat: ChatLayer
    private val menu = ItemMenu(this)
    private lateinit var photo: PhotoViewer
    private lateinit var lyricsViewer: LyricsViewer
    private lateinit var carry: CarryLayer
    private lateinit var note: NoteView

    /** Only the first time min is opened. */
    private var welcome: WelcomeView? = null
    private lateinit var blur: LaunchBlur
    private lateinit var arrival: Arrival
    private lateinit var shot: WallpaperShot

    /** The user went from the editor to set or show min a wallpaper: the editor opens again when they are back. */
    private var choosingWallpaper = false

    private val onTheme: (Theme) -> Unit = ::applyTheme
    private val onGroups: () -> Unit = ::showGroups
    private val onWallpaper: () -> Unit = { backRoot(clear = false) }
    private val onSearchChanged: () -> Unit = {
        search.showResults()
        refreshLive()
    }
    private val onSetting: (SettingItem) -> Unit = { item ->
        settingsView.settingChanged(item)
        when (item) {
            SettingsRegistry.STATUS_BAR -> applyStatusBar()
            SettingsRegistry.WIDGETS -> applyWidgets()
            SettingsRegistry.WIDGET_COLOURS -> app.theme.refresh()
            SettingsRegistry.MUSIC_MODE -> applyMusicMode()
            else -> Unit
        }
    }
    private val onUpdate: () -> Unit = ::tellUpdate
    private var backCallback: OnBackInvokedCallback? = null

    /** The user went to a system page to grant something; re-check permissions when they return. */
    private var awaitingPermissions = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = MinApp.of(this)
        app.turn(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        // Draw behind the system bars; every layer pads itself from the insets. (API 35 does this by
        // default for apps targeting it; 31–34 need it asked for.)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }

        home = HomeView(this, app.settings, app.wallpaper, app.prefs, app.nowPlaying, { app.player }, { app.lyrics }, app.signals, this)
        widgets = WidgetsLayer(this, app.settings, app.widgetPage, app.phoneWidgets, app.ownWidgets, this)
        picker = WidgetPicker(this, app.settings, app.phoneWidgets, app::ownPicks, app.background, ::add)
        val backdrop = Backdrop(home)
        search = SearchLayer(this, app.settings, app.engine, app.searchExecutor, backdrop, this)
        settingsView = SettingsView(this, app.settings, backdrop, app.shelves, this, ::closeSettings)
        studio = StudioView(this, app.theme, app.settings, home, ::closeStudio, ::openSettings, ::chooseWallpaper, ::askForWallpaper, onMenu = { options, anchor -> popup.show(options, anchor) })
        chat = ChatLayer(
            this, app.settings, app.chats,
            onGrow = { p ->
                search.giveWay(p)
                settingsView.giveWay(p)
            },
            onClosed = { if (search.isOpen) search.takeBack() else window.insetsController?.hide(WindowInsets.Type.ime()) },
        )
        popup = ContextPopup(this, app.settings, backdrop, listOf(widgets, picker, search, settingsView, studio, chat))
        photo = PhotoViewer(this, app.settings, app.background)
        lyricsViewer = LyricsViewer(this, app.settings, app.wallpaper, app.nowPlaying) { app.lyrics }
        carry = CarryLayer(this, app.settings, home, app.groups)
        note = NoteView(this, app.settings, backdrop, listOf(studio))
        root = FrameLayout(this).apply {
            for (layer in listOf(home, widgets, picker, search, settingsView, studio, note, chat, photo, lyricsViewer, popup, carry)) addView(layer, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        if (app.isNew) welcome = WelcomeView(this, app.settings, app.theme.fonts, Template.all(assets), this).also { root.addView(it) }
        setContentView(root)
        blur = LaunchBlur(this, root, app.settings)
        shot = WallpaperShot(this, root, { ShotCue(this, app.settings, app.theme.fonts) }, ::tookShot, onLeaving = { choosingWallpaper = studio.isOpen }, onOver = ::applyStatusBar)
        arrival = Arrival(this, root, blur, app.settings, hasWallpaper = { app.theme.tokens.wallOn }, onHere = ::seen) { p ->
            home.arrive(p, washes = app.settings[SettingsRegistry.UNLOCK] == SettingsRegistry.UNLOCK_WASH)
            backRoot(clear = p < 1f)
        }
        app.wallpaper.addListener(onWallpaper)

        app.theme.addListener(onTheme)
        app.apps.addListener(onGroups)
        app.groups.addListener(onGroups)
        app.addSearchListener(onSearchChanged)
        app.settings.addListener(onSetting)
        app.updates.addListener(onUpdate)
        if (app.apps.isLoaded) showGroups()
        applyStatusBar()
        app.ui = this
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cb = OnBackInvokedCallback { back() }
            backCallback = cb
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        }
        if (savedInstanceState == null) received(intent)
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            backCallback = null
        }
        app.theme.removeListener(onTheme)
        app.apps.removeListener(onGroups)
        app.groups.removeListener(onGroups)
        app.removeSearchListener(onSearchChanged)
        app.settings.removeListener(onSetting)
        app.updates.removeListener(onUpdate)
        app.wallpaper.removeListener(onWallpaper)
        blur.release()
        arrival.release()
        if (app.ui === this) app.ui = null
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        applyWidgets()
        applyMusicMode()
        arrival.onStart()
        blur.onStart()
        app.wallpaperSync.follow()
        if (app.settings[SettingsRegistry.TELL_UPDATES]) app.updates.checkDaily()
        if (choosingWallpaper) {
            choosingWallpaper = false
            openStudio()
        }
    }

    override fun onResume() {
        super.onResume()
        arrival.onResume()
        blur.onResume()
        refreshLive() // switches and levels may have changed while away
        if (awaitingPermissions) {
            awaitingPermissions = false
            app.permissionsChanged()
            settingsView.refresh()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) arrival.play()
        blur.onWindowFocusChanged(hasFocus)
        seen()
        tellUpdate()
    }

    /** Home is really being looked at, not only started behind the lock screen: a cover that changed meanwhile comes in now. */
    private fun seen() {
        if (hasWindowFocus() && arrival.isHere) app.musicLook.isSeen = true
    }

    /** Leaving (an app opened, the screen went off): come back to a clean home, without animation. */
    override fun onStop() {
        super.onStop()
        app.signals.seen()
        app.musicLook.isSeen = false
        app.phoneWidgets.stop()
        // Off setting a widget up, the page waits as it is.
        if (!app.phoneWidgets.isBusy) {
            picker.reset()
            widgets.reset()
        }
        blur.onStop()
        arrival.onStop()
        carry.reset()
        shot.end()
        note.reset()
        popup.reset()
        chat.reset()
        photo.reset()
        lyricsViewer.reset()
        search.reset()
        studio.reset()
        settingsView.reset()
    }

    /** Home pressed while already home: everything animates shut. min opened from its own search: its settings. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (received(intent)) return
        blur.onNewIntent()
        if (hasWindowFocus() && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            openSettings()
            return
        }
        if (hasWindowFocus() || popup.isShowing) {
            popup.dismiss()
            photo.close()
            lyricsViewer.close()
            chat.close()
            picker.close()
            if (widgets.isOpen) widgets.close()
            if (studio.isOpen) closeStudio()
            if (settingsView.isOpen) settingsView.close()
            if (search.isOpen) search.close()
        }
    }

    /**
     * Something handed to min rather than home pressed: a file or a link shared into it opens the bar
     * to name it; other shared text is searched; a shortcut an app asks to pin is taken, and search
     * shows it found by its name. Returns whether [intent] was one of those.
     */
    private fun received(intent: Intent): Boolean {
        when (intent.action) {
            Intent.ACTION_SEND -> {
                popup.reset()
                if (studio.isOpen) closeStudio()
                if (settingsView.isOpen) settingsView.close()
                val names = app.names
                val stream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
                when {
                    stream != null -> if (DesignFile.mayBe(intent.type)) app.background.execute {
                        val read = readDesign(stream)
                        app.main.post { if (read != null) addDesign(read) else nameFile(stream, intent.type, subject) }
                    } else nameFile(stream, intent.type, subject)
                    Patterns.WEB_URL.matcher(text).matches() -> search.name("this link", subject) { name ->
                        if (name.isNotEmpty()) names.add(name, Names.Target.Link(text))
                    }
                    else -> search.open(text)
                }
            }
            LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT -> {
                val request = getSystemService(LauncherApps::class.java).getPinItemRequest(intent) ?: return true
                val shortcut = request.shortcutInfo
                if (request.isValid && shortcut != null && request.accept()) {
                    (shortcut.shortLabel ?: shortcut.longLabel)?.let { search.open(it.toString()) }
                }
            }
            else -> return false
        }
        return true
    }

    private fun nameFile(stream: Uri, type: String?, subject: String) = search.name("this ${type?.substringBefore('/') ?: "file"}", subject) { name ->
        if (name.isNotEmpty()) app.background.execute {
            val kept = app.names.keep(contentResolver, stream) ?: return@execute
            app.main.post { app.names.add(name, kept.first) }
        }
    }

    /** What was shared into min, if it is a home design. Slow (disk). */
    private fun readDesign(stream: Uri): DesignFile.Read? = try {
        val size = contentResolver.openAssetFileDescriptor(stream, "r")?.use { it.length } ?: 0L
        if (size > DesignFile.MOST_BYTES) null
        else contentResolver.openInputStream(stream)?.use { it.reader().readText() }?.let(DesignFile::read)
    } catch (e: IOException) {
        Log.w(TAG, "couldn't read what was shared", e)
        null
    } catch (e: SecurityException) {
        Log.w(TAG, "not allowed to read what was shared", e)
        null
    }

    /** A home design came in a file: it joins the saved ones, and the editor opens on them. */
    private fun addDesign(read: DesignFile.Read) {
        app.designs.save(read.design.copy(photo = read.photo?.let(app.wallpaper::keep)))
        if (!studio.isOpen) openStudio()
        studio.openDesigns()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (app.turn(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)) studio.turned()
        app.theme.refresh() // sizes are in sp/dp: re-derive for the new density or font scale
    }

    @Deprecated("Back before API 33; newer versions use the OnBackInvokedCallback registered in onCreate")
    override fun onBackPressed() {
        back()
    }

    /** Back closes the topmost thing; on bare home it does nothing (a launcher has nowhere to go back to). */
    private fun back() {
        when {
            welcome != null -> Unit
            shot.isBare -> shot.end()
            popup.isShowing -> popup.dismiss()
            note.isShowing -> note.putOff()
            photo.isOpen -> photo.close()
            lyricsViewer.isOpen -> lyricsViewer.close()
            chat.isOpen -> chat.close()
            studio.back() -> Unit
            settingsView.isOpen -> settingsView.back()
            search.isOpen -> search.close()
            picker.isOpen -> picker.close()
            else -> widgets.back()
        }
    }

    private fun applyTheme(theme: Theme) {
        home.applyTheme(theme)
        backRoot(clear = false)
        dress(note, theme.atReadingSize)
        dress(widgets, theme)
        dress(picker, theme.atReadingSize)
        dress(search, theme.atReadingSize)
        dress(chat, theme.atReadingSize)
        dress(settingsView, theme.atReadingSize)
        dress(studio, theme)
        dress(lyricsViewer, theme.atReadingSize)
        dress(popup, theme.atReadingSize)
        val light = if (theme.dark) 0 else WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(
            light, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
    }

    /** While colours glide, a [layer] nobody sees waits for the last of them: restyling it on every frame would cost the frame. */
    private fun <L> dress(layer: L, theme: Theme) where L : View, L : Themed {
        if (!app.theme.isMorphing || layer.visibility == View.VISIBLE) layer.applyTheme(theme)
    }

    /**
     * What is behind everything: the background colour, or nothing ([clear], or when home has no photo
     * of its own to draw), so the phone's wallpaper behind min's window shows.
     */
    private fun backRoot(clear: Boolean) = root.setBackgroundColor(if (clear || home.showsThrough) Color.TRANSPARENT else app.theme.theme.bg)

    private fun applyStatusBar() {
        val controller = window.insetsController ?: return
        controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (app.settings[SettingsRegistry.STATUS_BAR]) controller.show(WindowInsets.Type.statusBars())
        else controller.hide(WindowInsets.Type.statusBars())
    }

    /** The widgets page as the user has it: apps' widgets are kept up to date only while there is one and min can be seen. */
    private fun applyWidgets() {
        if (hasWidgets) app.phoneWidgets.start() else {
            app.phoneWidgets.stop()
            widgets.reset()
        }
    }

    /** Everything that says how it is now (on home, on the widgets page) says it again. */
    private fun refreshLive() {
        home.refreshLive()
        widgets.refresh()
    }

    private fun applyMusicMode() {
        val on = app.settings[SettingsRegistry.MUSIC_MODE]
        home.setMusicMode(on)
        widgets.setMusicMode(on)
        studio.syncMusicMode()
    }

    private fun showGroups() {
        home.setGroups(app.groups.all, app.engine::find)
        if (app.apps.isLoaded) welcome?.ready()
    }

    // ------------------------------------------------------------------ WelcomeView.Host

    override fun homeOf(template: Template): Pair<HomeView, Theme> {
        val theme = app.theme.derive(lookOf(template))
        val small = HomeView(this, app.settings, app.wallpaper, app.prefs, app.nowPlaying, { app.player }, { app.lyrics }, app.signals, this)
        small.applyTheme(theme)
        small.setGroups(template.dress(app.groups.all), app.engine::find)
        return small to theme
    }

    /** [template]'s look here. On the phone's own wallpaper its text suits that; the wallpaper is worn plain until min may read it. */
    private fun lookOf(template: Template) = template.look.let { look ->
        if (look.wallOn) app.wallpaperSync.guess()?.let { look.withPhoto(it, show = true) } ?: look else look
    }

    override fun chosen(template: Template) {
        app.groups.replaceAll(template.dress(app.groups.all))
        app.theme.update(lookOf(template))
        app.theme.save()
    }

    /** The wheel goes, and what is left is home, looking just the same. The phone's wallpaper can be softened once min may read it. */
    override fun welcomed(template: Template) {
        app.welcomed()
        root.removeView(welcome)
        welcome = null
        val next = { if (template.look.wallOn && template.look.wallFx.needsPhoto) askForWallpaper() }
        if (Permissions.isGranted(this, Permissions.HOME)) next() else askToBeHome(next)
    }

    /** What comes after the user was asked to make min the home app, whatever they said. */
    private var afterHome: (() -> Unit)? = null

    /** Asked once, when there is a home to come back to; Android itself has the last word. Settings keeps a line for it. */
    private fun askToBeHome(next: () -> Unit) = note.show(
        Note(
            "Make min your home", "Then the home button always brings you back here.", "Yes",
            run = {
                note.hide()
                afterHome = next
                @Suppress("DEPRECATION")
                startActivityForResult(getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME), HOME_REQUEST)
            },
            no = "Not now", later = next,
        ),
    )

    /**
     * What the wallpaper is to wear can only be drawn on a picture of it, which min can't get at by itself:
     * the user is asked for one, unless they let min into their files (then it is read right away).
     */
    private fun askForWallpaper() {
        if (Permissions.isGranted(this, Manifest.permission.MANAGE_EXTERNAL_STORAGE)) return app.wallpaperSync.follow()
        note.show(
            Note(
                "Show min your wallpaper", "Everything leaves the screen for a moment. Take a screenshot of it and pick it, and min can blur it, frost it, or turn it to glass.", "Show it",
                run = {
                    note.hide()
                    shot.start()
                },
                no = "Not now", later = {},
            ),
        )
    }

    private fun tookShot(picture: Uri) = app.wallpaperSync.take(ImageDecoder.createSource(contentResolver, picture))

    /** A new version is said on bare home, until the user puts it off; once it is on its way the card tells how far. */
    private fun tellUpdate() {
        when (val s = app.updates.state) {
            is Updates.State.Available -> if (isHomeBare && !note.isShowing && app.settings[SettingsRegistry.TELL_UPDATES] && app.updates.mayTell(s.release)) {
                note.show(Note("min ${s.release.version} is here", s.release.news, "Update", run = { app.updates.install(s.release) }, later = { app.updates.later(s.release) }))
            }
            is Updates.State.Coming -> note.say(s.words, s.percent / 100f)
            is Updates.State.Failed -> if (note.isShowing) {
                note.show(Note("min ${s.release.version} couldn't be installed", "", "Try again", run = { app.updates.install(s.release) }, later = { app.updates.later(s.release) }))
            }
            else -> Unit
        }
    }

    /** Home is in front with nothing over it. */
    private val isHomeBare
        get() = welcome == null && hasWindowFocus() && arrival.isHere && !popup.isShowing && !photo.isOpen && !lyricsViewer.isOpen && !chat.isOpen &&
            !studio.isOpen && !settingsView.isOpen && !search.isOpen && !picker.isOpen && !widgets.isOpen

    // ------------------------------------------------------------------ carrying

    /** Where the finger is, in window coordinates, for picking things up where they're held. */
    private var touchX = 0f
    private var touchY = 0f

    /** While something is carried, every touch is the carry's; nothing beneath sees it. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        arrival.play()
        if (shot.isBare) {
            if (e.actionMasked == MotionEvent.ACTION_UP) shot.touched()
            return true
        }
        touchX = e.x
        touchY = e.y
        if (carry.isCarrying) {
            carry.touch(e)
            return true
        }
        return super.dispatchTouchEvent(e)
    }

    /** [stay] brings up [item]'s menu; moving on from there carries it off. Whatever was handling the touch is told it's over. */
    private fun pickUp(item: SearchItem, source: View, fromHome: Boolean, stay: () -> Unit) {
        stay()
        val leave = {
            popup.handOver()
            if (search.isOpen) search.close()
        }
        if (!carry.start(item, source, touchX, touchY, fromHome, leave)) return
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, touchX, touchY, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    // ------------------------------------------------------------------ HomeView.Host

    override fun tapped(item: SearchItem, source: View) = run(item, source)

    /** Its menu comes out of it, and it can be moved on from there, unless home is slid aside. */
    override fun held(item: SearchItem, source: View) {
        val stay = { popup.show(menu.optionsFor(item, inSearch = false), source, home.sideOf(item), quiet = !widgets.isOpen); Unit }
        if (widgets.isOpen) stay() else pickUp(item, source, fromHome = true, stay)
    }

    override fun openSettings() = openSettings("")

    private fun openSettings(filter: String) {
        if (widgets.isOpen) widgets.close()
        if (search.isOpen) search.close()
        if (studio.isOpen) closeStudio()
        settingsView.open(filter)
    }

    override fun openEditor() {
        if (search.isOpen) search.close()
        openStudio()
    }

    override fun dragSearch(distance: Float) = search.dragOpen(distance)

    override fun releaseSearch(velocity: Float) = search.releaseOpen(velocity)

    override val hasWidgets get() = app.settings[SettingsRegistry.WIDGETS]

    override val isPageEmpty get() = widgets.isEmpty

    override fun dragWidgets(distance: Float) = widgets.drag(distance)

    override fun releaseWidgets(velocity: Float) = widgets.release(velocity)

    override fun closeWidgets() = widgets.close()

    override fun openLyrics() {
        if (search.isOpen) search.close()
        lyricsViewer.open()
    }

    override fun showMusicMenu(options: List<MenuOption>, anchor: View) {
        popup.show(options, anchor)
    }

    override fun openPlayer(source: View) {
        blur.out()
        app.nowPlaying.open(source)
    }

    override fun shareTrack(text: String, source: View) {
        blur.out()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(Intent.createChooser(intent, null))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "nothing handles share", e)
        }
    }

    override fun requestNotificationAccess() = requestPermission(Permissions.NOTIFICATIONS)

    override fun tappedSignal(signal: Signal, source: View) {
        val tap = signal.tap ?: return
        if (signal.opens) blur.out()
        tap(this, source)
    }

    override fun toggleMusicMode() {
        app.settings[SettingsRegistry.MUSIC_MODE] = !app.settings[SettingsRegistry.MUSIC_MODE]
    }

    // ------------------------------------------------------------------ WidgetsHost

    override fun pageMoved(offset: Float, share: Float) = home.shift(offset, share)

    override fun pickWidget() = picker.open(widgets.cells)

    override fun heldPage(x: Float, y: Float) {
        popup.showAt(listOf(MenuOption(Icons.panes, "Add widgets") { pickWidget() }, MenuOption(Icons.sliders, "Customise home") { openEditor() }), x, y)
    }

    override fun showMenu(options: List<MenuOption>, anchor: View) {
        popup.show(options, anchor, side = 1, through = true)
    }

    override fun setUpWidget(id: Int) = app.phoneWidgets.setUp(this, id)

    /** Picked: an app's widget may ask for something first (whether min may show it, how it should be set up). */
    private fun add(pick: Pick) {
        picker.close()
        when (pick) {
            is Pick.Own -> addWidget(What.Own(pick.widget.kind, pick.state), pick)
            is Pick.Phone -> app.phoneWidgets.add(this, pick.info) { id -> if (id != null) addWidget(What.Phone(id), pick) }
        }
    }

    /** It goes on the page, and the page to it. */
    private fun addWidget(what: What, pick: Pick) {
        widgets.open()
        widgets.open(app.widgetPage.add(what, pick.w, pick.h).key)
    }

    @Deprecated("The platform's own way; the activity-result library would be a new dependency")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == HOME_REQUEST) {
            afterHome?.invoke()
            afterHome = null
            return
        }
        if (!shot.onResult(requestCode, data) && !app.phoneWidgets.onResult(requestCode, resultCode)) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    // ------------------------------------------------------------------ SearchLayer.Host

    /** Every action runs through here, so leaving the launcher always plays the blur-out (and staying never does). */
    override fun run(item: SearchItem, action: ItemAction, source: View?) {
        if (action.opens) blur.out()
        action.run(this, source)
    }

    override val canChat get() = app.chats.canAsk

    /** What was typed starts a conversation, which the bar grows into. */
    override fun chat(text: String, bar: View) {
        val begun = app.chats.begin()
        app.chats.send(begun, text)
        chat.open(begun, bar, typing = true)
    }

    override fun openChat(chat: Chat, source: View) = this.chat.open(chat, source, typing = false)

    override fun heldChat(chat: Chat, source: View) {
        popup.show(listOf(MenuOption(Icons.trash, "Delete") { app.chats.delete(chat) }), source)
    }

    /** Only what search can find again can live on home (not an answer worked out from the query). */
    override fun pickUp(item: SearchItem, source: View, stay: () -> Unit) {
        if (canKeep(item)) pickUp(item, source, fromHome = false, stay) else stay()
    }

    override fun showMenu(item: SearchItem, anchor: View) =
        popup.show(menu.optionsFor(item, inSearch = true), anchor, app.theme.tokens.appsAt(app.theme.wide).column, quiet = canKeep(item))

    // ------------------------------------------------------------------ ItemMenu.Host

    override fun isOnHome(item: SearchItem) = item.id in app.groups

    override fun toggleHome(item: SearchItem) {
        if (isOnHome(item)) app.groups.remove(item.id) else app.groups.add(item.id)
    }

    private fun cardOf(item: SearchItem) = app.widgetPage.all.firstOrNull { it.what == What.Own(app.itemWidget.kind, item.id) }

    override fun isOnWidgets(item: SearchItem) = cardOf(item) != null

    override fun toggleWidgets(item: SearchItem) {
        val card = cardOf(item)
        if (card != null) return app.widgetPage.remove(card.key)
        if (search.isOpen) search.close()
        add(app.itemWidget.pick(item))
    }

    override fun isPinned(item: SearchItem) = item.id in app.pins

    override fun togglePin(item: SearchItem) = app.pins.toggle(item.id)

    override fun isHidden(item: SearchItem) = item.id in app.hidden

    override fun toggleHidden(item: SearchItem) = app.hidden.toggle(item.id)

    override fun share(item: SearchItem, source: View) {
        blur.out()
        item.share?.send(this, source)
    }

    override fun canKeep(item: SearchItem) = app.engine.find(item.id) != null

    override fun nameOf(item: SearchItem) = (item as? NamedItem)?.name?.name ?: app.names.nameOf(item.id)

    /** The bar opens to type the name; an empty one takes the name away. */
    override fun name(item: SearchItem) {
        val names = app.names
        val named = item as? NamedItem
        val about = named?.about?.title ?: item.title
        search.name(about, nameOf(item).orEmpty()) { name ->
            when {
                name.isEmpty() -> unname(item)
                named != null -> names.add(name, named.name.target)
                else -> names.add(name, Names.Target.Item(item.id))
            }
        }
    }

    /** The name goes; a link or file that was only kept under it goes with it. */
    override fun unname(item: SearchItem) {
        val names = app.names
        val name = (item as? NamedItem)?.name ?: names.all.firstOrNull { (it.target as? Names.Target.Item)?.id == item.id }
        name?.let(names::remove)
    }

    override fun openAppInfo(app: AppEntry, source: View) {
        blur.out()
        this.app.apps.openInfo(app, source)
    }

    // ------------------------------------------------------------------ SettingsHost

    /** The editor works on home itself, so settings steps aside first. */
    override fun openStudio() {
        settingsView.close()
        widgets.close()
        studio.open()
    }

    override fun forgetSearchHistory() = app.engine.usage.forget()

    override fun unhideResults() = app.hidden.clear()

    override fun openLink(url: String) {
        blur.out()
        Launch.start(this, null, Intent(Intent.ACTION_VIEW, Uri.parse(url)), TAG)
    }

    override fun requestPermission(permission: String) {
        val pages = Permissions.grantPages(this, permission)
        if (pages.isEmpty()) requestPermissions(arrayOf(permission), PERMISSION_REQUEST) else openFirstPage(pages)
    }

    /** One of the system's pages about min (the first the device has): what changed there is re-read when the user comes back. */
    private fun openFirstPage(pages: List<Intent>) {
        awaitingPermissions = true
        for (page in pages) {
            try {
                startActivity(page)
                return
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "no settings page for ${page.action}", e)
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSION_REQUEST) return
        val denied = permissions.indices.firstOrNull { grantResults.getOrNull(it) != PackageManager.PERMISSION_GRANTED }
        // Denied for good: the system won't ask again, so the only way left is the app's settings page.
        if (denied != null && !shouldShowRequestPermissionRationale(permissions[denied])) {
            openFirstPage(listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))))
        }
        app.permissionsChanged()
        settingsView.refresh()
    }

    // ------------------------------------------------------------------ LauncherUi (adb)

    override val isSearchOpen get() = search.isOpen
    override val isSettingsOpen get() = settingsView.isOpen
    override val isWidgetsOpen get() = widgets.isOpen
    override val query get() = search.query

    override fun openSearch(query: String) {
        popup.dismiss()
        if (studio.isOpen) closeStudio()
        if (settingsView.isOpen) settingsView.close()
        if (widgets.isOpen) widgets.close()
        search.open(query.ifEmpty { null })
    }

    override fun openWidgets() {
        if (search.isOpen) search.close()
        if (settingsView.isOpen) settingsView.close()
        if (studio.isOpen) closeStudio()
        widgets.open()
    }

    override fun closeSearch() = search.close()

    override fun closeSettings() = settingsView.close()

    /** [item] (on home, on a card, over adb) does what it usually does; one that changes in place (a switch) then says how it is. */
    override fun run(item: SearchItem, source: View?) {
        val action = item.actions.getOrNull(app.engine.defaultAction(item)) ?: item.actions.firstOrNull() ?: return
        app.engine.used(item, action)
        run(item, action, source)
        if (!action.opens) refreshLive()
    }

    /** The photo comes up over everything (search steps aside, taking the keyboard with it). */
    override fun showPhoto(uri: Uri) {
        photo.open(uri)
        if (search.isOpen) search.close()
        stayed()
    }

    private fun stayed() = blur.stay()

    override fun showSetting(setting: SettingItem) {
        if (setting is Action) {
            if (search.isOpen) search.close()
            setting.run(this)
        } else {
            openSettings(setting.title)
        }
    }

    private fun closeStudio() = studio.close()

    /**
     * Off to the phone's own wallpaper chooser: what is set there for the home screen is min's wallpaper
     * too ([dev.bhavyam.min.theme.WallpaperSync]). The editor opens again on the way back.
     */
    private fun chooseWallpaper() {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null))
            app.wallpaperSync.expect()
            choosingWallpaper = true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "nothing sets a wallpaper", e)
        }
    }

    private companion object {
        const val PERMISSION_REQUEST = 1
        const val HOME_REQUEST = 2
        const val TAG = "min/launcher"
    }
}
