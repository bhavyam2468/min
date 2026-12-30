package dev.bhavyam.min.modules.notifications

import android.content.ComponentName
import android.service.notification.StatusBarNotification
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.CatalogProvider
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.Permission
import dev.bhavyam.min.settings.Permissions
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * What notifications know, once the user opts in with notification access: the conversations that
 * notified lately (reachable after the notification is gone), and what is playing, with its
 * controls. Home's corner shows that something came and from which app, or that a call or directions run
 * ([NoticeSignals]). Nothing else is read from notifications beyond messaging ones and media sessions.
 */
object NotificationsModule : Module {
    override val id = "notifications"
    override val order = 250

    private val CHATS = Toggle(id, "Recent chats", null, true)
    private val ACCESS = Permission("notification_access", "Notification access", "Needed to see conversations that notified you", Permissions.NOTIFICATIONS)

    override fun install(host: ModuleHost) {
        // Asking the system is not free, so search reads this copy; it changes when the listener (dis)connects.
        var access = Permissions.isGranted(host.context, ACCESS.permission)
        val recent = RecentChats(host)
        val notices = NoticeSignals(host)
        host.nowPlaying.setNotificationListener(ComponentName(host.context, NotificationListener::class.java))

        NotificationBridge.receiver = object : NotificationBridge.Receiver {
            override fun connected(service: NotificationListener) {
                host.main.post {
                    access = true
                    val active = try {
                        service.activeNotifications ?: emptyArray()
                    } catch (_: Exception) {
                        emptyArray()
                    }
                    recent.load(active)
                    // What was there already is no news, but what runs still does.
                    for (sbn in active) notices.posted(sbn, loud = false)
                    host.nowPlaying.watch()
                    host.refreshSearch()
                }
            }

            override fun disconnected() {
                host.main.post {
                    access = Permissions.isGranted(host.context, ACCESS.permission)
                    host.refreshSearch()
                }
            }

            override fun posted(notification: StatusBarNotification, loud: Boolean) {
                host.main.post {
                    notices.posted(notification, loud)
                    if (recent.posted(notification)) host.refreshSearch()
                }
            }

            override fun removed(notification: StatusBarNotification) {
                host.main.post {
                    notices.removed(notification)
                    if (recent.removed(notification)) host.refreshSearch()
                }
            }
        }
        host.onPermissionsChanged {
            access = Permissions.isGranted(host.context, ACCESS.permission)
            host.refreshSearch()
        }

        host.searchProvider(object : CatalogProvider() {
            override val category = Category("recent_chats", "Recent chats")
            override val isAvailable get() = host.settings[CHATS] && access
            override val catalog: List<SearchItem> get() = recent.chats
        })
        host.widget(MusicWidget(host))
        host.settingsSection(SourcePage.People, Group(null, listOf(CHATS, ACCESS)))
    }
}
