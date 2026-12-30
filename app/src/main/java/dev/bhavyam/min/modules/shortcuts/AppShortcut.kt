package dev.bhavyam.min.modules.shortcuts

import android.content.ActivityNotFoundException
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.util.Log
import dev.bhavyam.min.apps.LaunchOptions
import dev.bhavyam.min.core.Thumbnail
import dev.bhavyam.min.icons.AppPicture
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * A place inside another app that the app itself offers: a recent chat or group, a playlist,
 * "new note", "scan QR". Found by its own name, or by the app's name followed by it ("whats mom").
 */
class AppShortcut(
    private val info: ShortcutInfo,
    appLabel: String,
    userSerial: Long,
    private val launcherApps: LauncherApps,
) : SearchItem {
    override val id = "shortcut:${info.`package`}/${info.id}#$userSerial"
    override val title = (info.shortLabel ?: info.longLabel).toString()
    override val detail = appLabel

    /** Whether it is a conversation (a chat or group), which search lists apart from the other places in apps. */
    val isConversation = info.categories?.contains(ShortcutInfo.SHORTCUT_CATEGORY_CONVERSATION) == true
    override val keys = listOfNotNull(title, info.longLabel?.toString()?.takeIf { it != title }, "$appLabel $title")
        .map(::SearchKey).toTypedArray()
    override val thumbnail = Thumbnail { _, size ->
        try {
            launcherApps.getShortcutIconDrawable(info, 0)?.let { AppPicture.of(it, size) }
        } catch (e: RuntimeException) { // its profile is locked, or min is no longer the home app
            Log.w(TAG, "no picture of shortcut $id", e)
            null
        }
    }
    override val actions = listOf(
        ItemAction(OPEN, "Open", Icons.open) { _, source ->
            val options = LaunchOptions(source)
            try {
                launcherApps.startShortcut(info, options.bounds, options.bundle)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "shortcut $id is gone", e)
            } catch (e: IllegalStateException) { // the profile it lives in is locked or stopped
                Log.w(TAG, "shortcut $id unavailable", e)
            } catch (e: SecurityException) { // min is no longer the home app
                Log.w(TAG, "shortcut $id not allowed", e)
            }
        },
    )

    private companion object {
        const val OPEN = "open"
        const val TAG = "min/shortcuts"
    }
}
