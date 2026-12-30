package dev.bhavyam.min.modules.notifications

import android.app.Notification
import android.service.notification.StatusBarNotification
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.signals.Signal

/**
 * What notifications put in home's corner: a call, directions, a stopwatch, an order on its way or a
 * download while they run, and the
 * latest notification that made itself heard, by its app's name only, until home is left or it is
 * gone. A tap goes to it.
 */
internal class NoticeSignals(private val host: ModuleHost) {

    /** The notification behind each signal shown, by the signal's id. */
    private val behind = HashMap<String, String>()

    /** [sbn] was posted; [loud] when it may sound or pop up, which quiet ones don't get to do here either. */
    fun posted(sbn: StatusBarNotification, loud: Boolean) {
        val before = behind.filterValues { it == sbn.key }.keys
        behind -= before
        show(sbn, loud)
        // What it was is over (a download that is done says so in the same notification).
        for (id in before) if (id !in behind) host.signals.drop(id)
    }

    private fun show(sbn: StatusBarNotification, loud: Boolean) {
        val n = sbn.notification
        if (sbn.packageName == host.context.packageName || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (!sbn.isClearable) return running(sbn)
        if (!loud || n.category == Notification.CATEGORY_TRANSPORT) return
        val app = host.context.packageManager.labelOf(sbn.packageName) ?: return
        raise(sbn, LATEST, Signal.Rank.Notification, if (n.category == Notification.CATEGORY_MESSAGE) Icons.message else Icons.bell, app, isNews = true)
    }

    fun removed(sbn: StatusBarNotification) {
        val gone = behind.filterValues { it == sbn.key }.keys
        for (id in gone) {
            behind -= id
            host.signals.drop(id)
        }
    }

    private fun running(sbn: StatusBarNotification) {
        when (sbn.notification.category) {
            Notification.CATEGORY_CALL -> raise(sbn, "call", Signal.Rank.Call, Icons.phone, "Call")
            Notification.CATEGORY_NAVIGATION -> raise(sbn, "directions", Signal.Rank.Directions, Icons.directions, "Directions")
            Notification.CATEGORY_STOPWATCH -> raise(sbn, "timer", Signal.Rank.Timer, Icons.timer, "Timer")
            else -> underWay(sbn)
        }
    }

    /** Something with an end to it: what an app asks the phone to follow (a cab, a delivery), or a plain bar filling up. */
    private fun underWay(sbn: StatusBarNotification) {
        val n = sbn.notification
        val app = host.context.packageManager.labelOf(sbn.packageName) ?: return
        if (n.extras.getString(Notification.EXTRA_TEMPLATE) == PROGRESS_STYLE || n.flags and FOLLOWED != 0) {
            return raise(sbn, "order", Signal.Rank.Order, Icons.pin, app)
        }
        val whole = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX)
        if (whole <= 0 || n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)) return
        val percent = (n.extras.getInt(Notification.EXTRA_PROGRESS).toLong() * PERCENT / whole).toInt()
        raise(sbn, "download", Signal.Rank.Download, Icons.download, "$app $percent%")
    }

    private fun raise(sbn: StatusBarNotification, id: String, rank: Signal.Rank, glyph: Icons.Icon, label: String, isNews: Boolean = false) {
        behind[id] = sbn.key
        val open = sbn.notification.contentIntent
        host.signals.raise(Signal(id, rank, glyph, label, opens = open != null, isNews = isNews, tap = open?.let {
            { context, view ->
                Launch.open(context, view, it, TAG)
                if (isNews) host.signals.drop(id)
            }
        }))
    }

    private companion object {
        const val LATEST = "notification"
        const val PERCENT = 100

        /** Android 16's way to show something under way, and its mark for what the phone is to keep in sight. */
        const val PROGRESS_STYLE = "android.app.Notification\$ProgressStyle"
        const val FOLLOWED = 0x40000
        const val TAG = "min/notifications"
    }
}
