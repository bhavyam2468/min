package dev.bhavyam.min.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import dev.bhavyam.min.apps.AppIndex
import dev.bhavyam.min.chat.ChatModel
import dev.bhavyam.min.music.LyricsSource
import dev.bhavyam.min.music.NowPlaying
import dev.bhavyam.min.music.PlayerBackend
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SettingItem
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.signals.Signals
import dev.bhavyam.min.tasks.Tasks
import dev.bhavyam.min.widgets.OwnWidget
import java.util.concurrent.Executor

/**
 * A feature that plugs into min. Each module lives in its own folder under `modules/` and holds
 * exactly one `object … : Module`; the build finds it (see `generateModuleIndex` in
 * `app/build.gradle.kts`), so adding a feature is adding a folder, and deleting the folder removes
 * the feature with nothing else to change. Modules use only the core, never each other
 * (`ModuleBoundaryTest` enforces it).
 */
interface Module {
    /** Stable and lowercase; also the prefix for anything the module stores. */
    val id: String

    /** Lower comes first: search columns left to right, settings sections top to bottom. */
    val order: Int

    /** Called once, when the app starts: register what the module adds. */
    fun install(host: ModuleHost)
}

/** What the core offers a module while it installs. */
interface ModuleHost {
    val context: Context
    val settings: SettingsStore
    val prefs: SharedPreferences

    /** Installed apps, shared by everything that needs them. */
    val apps: AppIndex

    /** The user's tasks: anything may add to them. */
    val tasks: Tasks

    /** What is playing across the phone's media sessions (and any registered [PlayerBackend]). */
    val nowPlaying: NowPlaying

    /** Direct playback bridge registered by a music module, if any. */
    val player: PlayerBackend?

    /** Live lyrics provider registered by a lyrics module, if any. */
    val lyrics: LyricsSource?

    /** What is going on right now, for home's corner to show. */
    val signals: Signals

    /** For slow work (disk, other apps); hand results back on [main]. */
    val background: Executor
    val main: Handler

    /** Adds a search column. `query` must be fast and must not block: keep data in memory and load it on [background]. */
    fun searchProvider(provider: SearchProvider)

    /** Offers [widget] for the widgets page. */
    fun widget(widget: OwnWidget)

    /** Gives min the AI its conversations are held with. */
    fun chatModel(model: ChatModel)

    /** Registers a direct playback backend (e.g., Spotify App Remote) used by [nowPlaying] and music mode. */
    fun registerPlayer(backend: PlayerBackend)

    /** Registers a live lyrics source for [nowPlaying]. */
    fun registerLyrics(source: LyricsSource)

    /** Adds [groups] to settings, on [page] with the modules like it: those without a title share the page's first card. Their toggles and choices are also readable and writable over adb. */
    fun settingsSection(page: SourcePage, vararg groups: Group)

    /** Adds [item] to the Plugins page: something to download or turn on that adds to min (an offline dictionary, another app's search). */
    fun plugin(item: SettingItem)

    /** Your data changed: search runs the current query again. Call on the main thread. */
    fun refreshSearch()

    /** Runs [action] when installed apps change (also once they first load). */
    fun onAppsChanged(action: () -> Unit)

    /** Runs [action] when the user may have granted or revoked a permission. */
    fun onPermissionsChanged(action: () -> Unit)

    /** Asks the user for [permission], in a dialog or on the page of the phone's settings that gives it. */
    fun ask(permission: String)
}
