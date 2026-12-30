package dev.bhavyam.min.modules.calendar

import android.content.ContentUris
import android.content.Intent
import android.provider.CalendarContract
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.RelativeTime
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * One occurrence of a calendar event, found by its title or where it is. Its row says when
 * ("Tue 4 pm", "Tomorrow 10:30", "Now"); opening it shows the event in the calendar app.
 */
internal class CalendarEvent(
    private val eventId: Long,
    override val title: String,
    /** As the calendar stores them; all-day events are stored as midnights in UTC. */
    private val begin: Long,
    private val end: Long,
    private val allDay: Boolean,
    location: String?,
    private val is24Hour: Boolean,
) : SearchItem {
    private val localBegin = if (allDay) localMidnight(begin) else begin
    private val localEnd = if (allDay) localMidnight(end) else end

    override val id = "event:$eventId:$begin"
    override val detail get() = RelativeTime.event(System.currentTimeMillis(), localBegin, localEnd, allDay, is24Hour)
    override val keys = listOfNotNull(title, location?.takeIf { it.isNotBlank() }).map(::SearchKey).toTypedArray()
    override val actions = listOf(
        ItemAction(OPEN, "Open", Icons.calendar) { context, source ->
            val event = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            val intent = Intent(Intent.ACTION_VIEW, event)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            Launch.start(context, source, intent, TAG)
        },
    )

    /** When it begins (null: it is all day). */
    val starts get() = begin.takeUnless { allDay }

    fun isOver(now: Long) = localEnd <= now

    companion object {
        /** The same calendar day, as midnight in [zone]: an all-day event is a date, whatever the time zone. */
        fun localMidnight(utcMidnight: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
            Instant.ofEpochMilli(utcMidnight).atOffset(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

        private const val OPEN = "open"
        private const val TAG = "min/calendar"
    }
}
