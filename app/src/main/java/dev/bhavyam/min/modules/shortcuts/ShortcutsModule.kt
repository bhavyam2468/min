package dev.bhavyam.min.modules.shortcuts

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.CatalogProvider
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * Search inside apps: every shortcut installed apps publish is a result, conversations (recent
 * chats and groups) under "Chats" and the rest (playlists, actions…) under "In apps". Only the home app may read them, so this works while min is the launcher;
 * it reloads when apps or their shortcuts change.
 */
object ShortcutsModule : Module {
    override val id = "shortcuts"
    override val order = 200

    private val CHATS = Toggle("chats", "Chats", null, true)
    private val PLACES = Toggle(id, "Inside apps", "Playlists, new note, scan", true)

    override fun install(host: ModuleHost) {
        val launcherApps = host.context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val users = host.context.getSystemService(Context.USER_SERVICE) as UserManager
        var chats: List<SearchItem> = emptyList()
        var places: List<SearchItem> = emptyList()
        var generation = 0

        val reload = Runnable {
            val ticket = ++generation
            val labels = host.apps.apps.associate { it.component.packageName to it.label }
            host.background.execute {
                val loaded = load(launcherApps, users, labels)
                host.main.post {
                    if (ticket != generation) return@post
                    val (conversations, others) = loaded.partition { it.isConversation }
                    chats = conversations
                    places = others
                    host.refreshSearch()
                }
            }
        }
        // Apps publish shortcuts in bursts (a new message updates several): settle before reloading.
        fun reloadSoon() {
            host.main.removeCallbacks(reload)
            host.main.postDelayed(reload, SETTLE_MS)
        }

        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) = reloadSoon()
            override fun onPackageRemoved(packageName: String, user: UserHandle) = Unit
            override fun onPackageAdded(packageName: String, user: UserHandle) = Unit
            override fun onPackageChanged(packageName: String, user: UserHandle) = Unit
            override fun onPackagesAvailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) = Unit
            override fun onPackagesUnavailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) = Unit
        }, host.main)
        host.onAppsChanged(::reloadSoon)

        host.searchProvider(object : CatalogProvider() {
            override val category = Category("chats", "Chats")
            override val isAvailable get() = host.settings[CHATS]
            override val catalog get() = chats
        })
        host.searchProvider(object : CatalogProvider() {
            override val category = Category("shortcuts", "In apps")
            override val isAvailable get() = host.settings[PLACES]
            override val catalog get() = places
        })
        host.settingsSection(SourcePage.People, Group(null, listOf(CHATS, PLACES)))
    }

    private fun load(launcherApps: LauncherApps, users: UserManager, labels: Map<String, String>): List<AppShortcut> {
        if (!launcherApps.hasShortcutHostPermission()) return emptyList()
        val query = ShortcutQuery().setQueryFlags(
            ShortcutQuery.FLAG_MATCH_DYNAMIC or ShortcutQuery.FLAG_MATCH_MANIFEST or
                ShortcutQuery.FLAG_MATCH_PINNED or ShortcutQuery.FLAG_MATCH_CACHED,
        )
        val out = ArrayList<AppShortcut>()
        for (user in launcherApps.profiles) {
            val found = try {
                launcherApps.getShortcuts(query, user)
            } catch (e: IllegalStateException) { // a locked or stopped profile
                Log.w(TAG, "shortcuts of $user unavailable", e)
                null
            } catch (e: SecurityException) { // no longer the home app
                Log.w(TAG, "shortcuts not allowed", e)
                return emptyList()
            } ?: continue
            val serial = users.getSerialNumberForUser(user)
            for (info in found) {
                if (!info.isEnabled) continue
                val app = labels[info.`package`] ?: continue
                if ((info.shortLabel ?: info.longLabel).isNullOrBlank()) continue
                out += AppShortcut(info, app, serial, launcherApps)
            }
        }
        return out.distinctBy { it.id }
    }

    private const val SETTLE_MS = 600L
    private const val TAG = "min/shortcuts"
}
