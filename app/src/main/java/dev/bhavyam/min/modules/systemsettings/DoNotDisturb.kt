package dev.bhavyam.min.modules.systemsettings

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * Do Not Disturb as a result: the action switches it, and the detail says whether it is on. Android
 * lets an app turn it on only once the user has granted it Do Not Disturb access, so until then
 * the action opens the page where that is granted. Since Android 15 an app can turn off only what it
 * turned on itself: when it is still on after trying, its own page opens, one touch from off.
 */
internal class DoNotDisturb(private val manager: NotificationManager, private val main: Handler) : SearchItem {
    private var cachedAt = 0L
    private var cachedOn = false

    override val isSwitch get() = true
    override val isOn: Boolean
        get() {
            val now = SystemClock.elapsedRealtime()
            if (cachedAt != 0L && now - cachedAt < CACHE_MS) return cachedOn
            cachedAt = now
            cachedOn = manager.currentInterruptionFilter.let {
                it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            }
            return cachedOn
        }

    /** It changed: ask the phone again. */
    fun forget() {
        cachedAt = 0L
    }

    override val id = "setting:dnd"
    override val title = "Do Not Disturb"
    override val isLive get() = true
    override val detail get() = if (isOn) "On" else "Off"
    override val keys = arrayOf("Do Not Disturb", "DND", "Silent", "Settings do not disturb", "focus").map(::SearchKey).toTypedArray()
    override val actions = listOf(
        ItemAction("toggle", "Toggle", Icons.moon, opens = false) { context, source ->
            forget()
            val allowed = manager.isNotificationPolicyAccessGranted
            when {
                isOn -> {
                    if (allowed) manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    main.postDelayed({
                        forget()
                        if (isOn) openPage(context, source)
                    }, if (allowed) SETTLE_MS else 0L)
                }
                allowed -> {
                    manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    cachedOn = true
                }
                else -> Launch.start(context, source, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), TAG)
            }
        },
        ItemAction("full", "All settings", Icons.open) { context, source ->
            Launch.start(context, source, Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS), TAG)
        },
    )

    /** Do Not Disturb's own page, which only Android's source names, or the nearest one that has a name. */
    private fun openPage(context: Context, source: View?) {
        val page = Intent(PAGE).takeIf { it.resolveActivity(context.packageManager) != null }
        Launch.start(context, source, page ?: Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS), TAG)
    }

    private companion object {
        const val PAGE = "android.settings.ZEN_MODE_SETTINGS"

        /** How long the phone takes to say it is off. */
        const val SETTLE_MS = 250L
        const val CACHE_MS = 300L
        const val TAG = "min/settings"
    }
}
