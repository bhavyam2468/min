package dev.bhavyam.min.modules.time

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
import java.time.Instant
import java.time.LocalDate

/**
 * The time in other places and the arithmetic of dates, answered in the search bar without a
 * network: "tokyo time", "pst", "days until dec 25", "what day is 4 july".
 */
object TimeModule : Module {
    override val id = "time"
    override val order = 70

    private val ENABLED = Toggle(id, "Time and dates", "Time in Tokyo, days until 1 May", true)

    override fun install(host: ModuleHost) {
        host.searchProvider(object : SearchProvider {
            override val category = Category("time", "Time")
            override val isAvailable get() = host.settings[ENABLED]

            override fun query(query: Query, out: Hits) {
                val text = query.normalized
                val item = PlaceTime.find(text)?.let { TimeItem.clock(it, Instant.now(), DateFormat.is24HourFormat(host.context)) }
                    ?: DateMath.answer(text, LocalDate.now())?.let(TimeItem::of)
                    ?: return
                out.add(item, Hits.ANSWER)
            }
        })
        host.settingsSection(SourcePage.Answers, Group(null, listOf(ENABLED)))
    }
}
