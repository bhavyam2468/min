package dev.bhavyam.min.modules.calendar

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract.Instances
import android.text.format.DateFormat

/**
 * Events from a week ago to two months ahead, one per occurrence (repeating events are expanded by
 * the calendar). Upcoming ones come first, soonest first, then the past, most recent first, which
 * is the order search lists equal matches in.
 */
internal object CalendarReader {
    fun read(context: Context): List<CalendarEvent> {
        val now = System.currentTimeMillis()
        val window = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - PAST_MS)
            ContentUris.appendId(it, now + AHEAD_MS)
        }.build()
        val projection = arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION)
        val is24Hour = DateFormat.is24HourFormat(context)
        val events = ArrayList<CalendarEvent>()
        context.contentResolver.query(window, projection, null, null, "${Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                events += CalendarEvent(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getInt(4) != 0, c.getString(5), is24Hour)
            }
        }
        val (past, upcoming) = events.partition { it.isOver(now) }
        return upcoming + past.asReversed()
    }

    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private const val PAST_MS = 7 * DAY_MS
    private const val AHEAD_MS = 60 * DAY_MS
}
