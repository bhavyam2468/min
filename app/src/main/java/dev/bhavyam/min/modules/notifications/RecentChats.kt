package dev.bhavyam.min.modules.notifications

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import dev.bhavyam.min.core.ModuleHost
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The last [MAX] conversations that notified, newest first. Each was a messaging notification (a
 * messaging style, or the message category). What is stored to outlive a restart is only what
 * lets a chat be found and opened again: its app, shortcut, name and time, never a message — and
 * only chats with a shortcut, since without one a chat can be opened only while its notification lasts.
 */
internal class RecentChats(private val host: ModuleHost) {
    private val packages = host.context.packageManager

    @Volatile
    var chats: List<Chat> = restore()
        private set

    private val save = Runnable { store() }

    /** What was already showing when the service connected. */
    fun load(active: Array<StatusBarNotification>) {
        for (sbn in active.sortedBy { it.postTime }) add(sbn)
    }

    /** Whether [sbn] was a conversation, so the list changed. */
    fun posted(sbn: StatusBarNotification): Boolean = add(sbn)

    /** A chat with no shortcut can't be opened once its notification is gone, so it goes too (true if the list changed). */
    fun removed(sbn: StatusBarNotification): Boolean {
        val gone = read(sbn) ?: return false
        if (gone.shortcutId == null) chats = chats.filter { it.key != gone.key }
        return gone.shortcutId == null
    }

    private fun add(sbn: StatusBarNotification): Boolean {
        val chat = read(sbn) ?: return false
        chats = (listOf(chat) + chats.filter { it.key != chat.key }).take(MAX)
        host.main.removeCallbacks(save)
        host.main.postDelayed(save, SAVE_DELAY_MS)
        return true
    }

    private fun read(sbn: StatusBarNotification): Chat? {
        val n = sbn.notification
        val isChat = n.extras.getString(Notification.EXTRA_TEMPLATE) == MESSAGING_STYLE || n.category == Notification.CATEGORY_MESSAGE
        if (!isChat || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val title = (n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: n.extras.getCharSequence(Notification.EXTRA_TITLE))
            ?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val app = packages.labelOf(sbn.packageName) ?: return null
        return Chat(sbn.packageName, n.shortcutId, title, sbn.postTime, app, n.contentIntent, sbn.user)
    }

    private fun store() {
        val rows = JSONArray()
        for (chat in chats) {
            val shortcut = chat.shortcutId ?: continue
            rows.put(JSONObject().put(PACKAGE, chat.packageName).put(SHORTCUT, shortcut).put(TITLE, chat.title).put(TIME, chat.time))
        }
        host.prefs.edit().putString(PREF, rows.toString()).apply()
    }

    private fun restore(): List<Chat> {
        val stored = host.prefs.getString(PREF, null) ?: return emptyList()
        val restored = ArrayList<Chat>()
        try {
            val rows = JSONArray(stored)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val app = packages.labelOf(row.getString(PACKAGE)) ?: continue
                restored += Chat(row.getString(PACKAGE), row.getString(SHORTCUT), row.getString(TITLE), row.getLong(TIME), app, null, Process.myUserHandle())
            }
        } catch (e: JSONException) { // unreadable: start with none
            return emptyList()
        }
        return restored
    }

    private companion object {
        const val MAX = 100
        const val SAVE_DELAY_MS = 2_000L
        const val MESSAGING_STYLE = "android.app.Notification\$MessagingStyle"
        const val PREF = "notifications_chats"
        const val PACKAGE = "package"
        const val SHORTCUT = "shortcut"
        const val TITLE = "title"
        const val TIME = "time"
    }
}
