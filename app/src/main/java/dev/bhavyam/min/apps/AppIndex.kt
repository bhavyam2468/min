package dev.bhavyam.min.apps

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.view.View
import java.util.concurrent.Executor

/**
 * Every launchable activity of every profile, in alphabetical order. Loaded on [background],
 * published on [main], and reloaded whenever a package is installed, removed or changed.
 */
class AppIndex(
    context: Context,
    private val background: Executor,
    private val main: Handler,
) {
    private val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    private val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
    private val listeners = ArrayList<() -> Unit>()
    private var generation = 0
    private var byKey: Map<String, AppEntry> = emptyMap()

    @Volatile
    var apps: List<AppEntry> = emptyList()
        private set
    var isLoaded = false
        private set

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
        override fun onPackagesAvailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) = reload()
    }

    init {
        launcherApps.registerCallback(packageCallback, main)
        reload()
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    operator fun get(key: String): AppEntry? = byKey[key]

    /** [app]'s icon as it ships it, or null when it is gone. Reads the package: not for the main thread. */
    fun icon(app: AppEntry): Drawable? = try {
        launcherApps.resolveActivity(Intent().setComponent(app.component), app.user)?.getIcon(0)
    } catch (e: Exception) {
        Log.w(TAG, "no icon for ${app.component}", e)
        null
    }

    fun launch(app: AppEntry, source: View?) {
        val options = LaunchOptions(source)
        try {
            launcherApps.startMainActivity(app.component, app.user, options.bounds, options.bundle)
        } catch (e: Exception) {
            Log.w(TAG, "couldn't launch ${app.component}", e)
        }
    }

    fun openInfo(app: AppEntry, source: View?) {
        val options = LaunchOptions(source)
        try {
            launcherApps.startAppDetailsActivity(app.component, app.user, options.bounds, options.bundle)
        } catch (e: Exception) {
            Log.w(TAG, "couldn't open info for ${app.component}", e)
        }
    }

    private fun reload() {
        val ticket = ++generation
        background.execute {
            val loaded = load()
            main.post { if (ticket == generation) publish(loaded) }
        }
    }

    private fun load(): List<AppEntry> {
        val unique = LinkedHashMap<String, AppEntry>()
        for (user in launcherApps.profiles) {
            val serial = userManager.getSerialNumberForUser(user)
            val activities = try {
                launcherApps.getActivityList(null, user)
            } catch (e: Exception) {
                Log.w(TAG, "couldn't list apps for $user", e)
                continue
            }
            for (info in activities) {
                val key = "${info.componentName.flattenToShortString()}#$serial"
                unique.getOrPut(key) { AppEntry(info.label.toString(), info.componentName, user, key) }
            }
        }
        return unique.values.toList()
    }

    private fun publish(loaded: List<AppEntry>) {
        apps = loaded.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        byKey = apps.associateBy { it.key }
        isLoaded = true
        for (i in listeners.indices) listeners[i]()
    }

    private companion object {
        const val TAG = "min/apps"
    }
}
