package dev.bhavyam.min.modules.calendar

import android.Manifest
import android.provider.CalendarContract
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

/** Calendar events in search, by title or place: the next two months and the past week, once allowed; the next one in home's corner just before it begins. */
object CalendarModule : Module {
    override val id = "calendar"
    override val order = 120

    private val ENABLED = Toggle(id, "Calendar", null, true)

    override fun install(host: ModuleHost) {
        var onChange: () -> Unit = host::refreshSearch
        val events = LiveSnapshot(host, Manifest.permission.READ_CALENDAR, CalendarContract.CONTENT_URI, emptyList(), { onChange() }) {
            CalendarReader.read(host.context)
        }
        val next = NextEvent(host) { events.value }
        onChange = {
            next.look()
            host.refreshSearch()
        }
        host.searchProvider(object : CatalogProvider() {
            override val category = Category("calendar", "Calendar")
            override val isAvailable get() = host.settings[ENABLED] && events.isAllowed
            override val catalog: List<SearchItem> get() = events.value
        })
        host.onPermissionsChanged(events::refresh)
        events.refresh()
        host.settingsSection(SourcePage.Phone, Group(null, listOf(ENABLED, Permission("calendar_access", "Your calendar", "Find events by title or place", Manifest.permission.READ_CALENDAR))))
    }
}
