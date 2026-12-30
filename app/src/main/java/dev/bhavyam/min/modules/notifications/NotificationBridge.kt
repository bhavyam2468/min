package dev.bhavyam.min.modules.notifications

import android.service.notification.StatusBarNotification

/**
 * Where the system-made [NotificationListener] meets the module. The system creates the service
 * itself, so it can't be handed anything; it reports here, and the module listens (always on
 * the main thread, where the service's callbacks arrive).
 */
internal object NotificationBridge {
    interface Receiver {
        fun connected(service: NotificationListener)
        fun disconnected()
        
        /** [loud]: it may sound or pop up; quiet ones only lie in the shade. */
        fun posted(notification: StatusBarNotification, loud: Boolean)

        fun removed(notification: StatusBarNotification)
    }

    var receiver: Receiver? = null
}
