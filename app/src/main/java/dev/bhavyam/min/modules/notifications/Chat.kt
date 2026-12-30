package dev.bhavyam.min.modules.notifications

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserHandle
import android.util.Log
import dev.bhavyam.min.apps.LaunchOptions
import dev.bhavyam.min.core.RelativeTime
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * A conversation that notified you lately, found by its name or by the app's name and then it
 * ("whats mom"). Opening it starts the app's shortcut for the chat, which still works after the
 * notification is gone; failing that, the notification's own intent, while it is still there.
 */
internal class Chat(
    val packageName: String,
    /** The app's shortcut for this conversation, when it gave one. */
    val shortcutId: String?,
    override val title: String,
    val time: Long,
    private val appLabel: String,
    private val intent: PendingIntent?,
    private val user: UserHandle,
) : SearchItem {
    /** What makes two notifications the same conversation. */
    val key = keyOf(packageName, shortcutId, title)

    override val id = "chat:$key"
    override val detail get() = "$appLabel · ${RelativeTime.ago(System.currentTimeMillis(), time)}"
    override val keys = arrayOf(SearchKey(title), SearchKey("$appLabel $title"))
    override val actions = listOf(
        ItemAction(OPEN, "Open", Icons.chat) { context, source ->
            val options = LaunchOptions(source)
            if (shortcutId == null || !startShortcut(context, options)) {
                try {
                    intent?.send(context, 0, null, null, null, null, options.bundle)
                } catch (e: PendingIntent.CanceledException) {
                    Log.w(TAG, "chat $id can no longer be opened", e)
                }
            }
        },
    )

    private fun startShortcut(context: Context, options: LaunchOptions): Boolean {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        return try {
            launcherApps.startShortcut(packageName, shortcutId!!, options.bounds, options.bundle, user)
            true
        } catch (e: ActivityNotFoundException) { // the shortcut is gone
            Log.w(TAG, "shortcut of $id is gone", e)
            false
        } catch (e: IllegalStateException) { // the profile it lives in is locked or stopped
            Log.w(TAG, "shortcut of $id unavailable", e)
            false
        } catch (e: SecurityException) { // min is no longer the home app
            Log.w(TAG, "shortcut of $id not allowed", e)
            false
        }
    }

    companion object {
        fun keyOf(packageName: String, shortcutId: String?, title: String) = "$packageName/${shortcutId ?: title}"

        private const val OPEN = "open"
        private const val TAG = "min/notifications"
    }
}
