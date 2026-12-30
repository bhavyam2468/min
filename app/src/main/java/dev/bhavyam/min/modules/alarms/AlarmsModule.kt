package dev.bhavyam.min.modules.alarms

import android.text.format.DateFormat
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * Alarms and timers from the search bar, with no command to type: "7am", "wake me at 6:30",
 * "10 min", "1h 30m". The first tap sets it in the clock app without opening it. The next one shows in
 * home's corner when it is near ([NextAlarm]).
 */
object AlarmsModule : Module {
    override val id = "alarms"
    override val order = 60

    private val ENABLED = Toggle(id, "Alarms and timers", "7am, 10 min", true)

    override fun install(host: ModuleHost) {
        NextAlarm(host)
        host.searchProvider(object : SearchProvider {
            override val category = Category("clock", "Clock")
            override val isAvailable get() = host.settings[ENABLED]

            override fun query(query: Query, out: Hits) {
                val request = ClockRequest.parse(query.normalized) ?: return
                out.add(ClockItem.of(request, DateFormat.is24HourFormat(host.context)), Hits.ANSWER)
            }
        })
        host.settingsSection(SourcePage.Phone, Group(null, listOf(ENABLED)))
    }
}
