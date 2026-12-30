package dev.bhavyam.min.modules.messages

import android.Manifest
import android.provider.Telephony
import dev.bhavyam.min.core.LiveSnapshot
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.CatalogProvider
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.Permission
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/** Text conversations in search, by who they are with or what was said, once allowed. */
object MessagesModule : Module {
    override val id = "messages"
    override val order = 110

    private val ENABLED = Toggle(id, "Messages", null, true)

    override fun install(host: ModuleHost) {
        val threads = LiveSnapshot(host, Manifest.permission.READ_SMS, Telephony.Sms.CONTENT_URI, emptyList()) {
            SmsReader.read(host.context)
        }
        host.searchProvider(object : CatalogProvider() {
            override val category = Category("messages", "Messages")
            override val isAvailable get() = host.settings[ENABLED] && threads.isAllowed
            override val catalog: List<SearchItem> get() = threads.value
        })
        host.onPermissionsChanged(threads::refresh)
        threads.refresh()
        host.settingsSection(SourcePage.People, Group(null, listOf(ENABLED, Permission("sms_access", "Your text messages", "Find conversations and what was said in them", Manifest.permission.READ_SMS))))
    }
}
