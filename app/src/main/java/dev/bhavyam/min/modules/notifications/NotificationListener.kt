package dev.bhavyam.min.modules.notifications

import android.app.NotificationManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * The permission, and the eyes: once the user gives min notification access, the system runs this
 * service and tells it what is posted and removed. It keeps nothing itself; everything is
 * passed to the module through [NotificationBridge].
 */
class NotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        NotificationBridge.receiver?.connected(this)
    }

    override fun onListenerDisconnected() {
        NotificationBridge.receiver?.disconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, ranks: RankingMap) {
        val rank = Ranking()
        val loud = ranks.getRanking(sbn.key, rank) && rank.importance >= NotificationManager.IMPORTANCE_DEFAULT && rank.matchesInterruptionFilter()
        NotificationBridge.receiver?.posted(sbn, loud)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        NotificationBridge.receiver?.removed(sbn)
    }
}
