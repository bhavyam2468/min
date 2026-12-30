package dev.bhavyam.min.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * How search words a moment in time: "2h ago", "Yesterday", "Tue 4 pm". Every source that shows
 * when something happened (calls, messages, events, downloads, chats) goes through here, so they
 * all read alike. Pure: the time zone and locale are arguments, so the tests can pin them.
 */
object RelativeTime {

    /** Past moments: "just now", "5m ago", "2h ago", "yesterday", "3d ago", then the date ("3 Nov"). */
    fun ago(now: Long, then: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val minutes = (now - then) / MINUTE_MS
        if (minutes < 1) return "just now"
        val days = daysFromThenToNow(now, then, zone)
        return when {
            days == 0L -> if (minutes < MINUTES_PER_HOUR) "${minutes}m ago" else "${minutes / MINUTES_PER_HOUR}h ago"
            days == 1L -> "yesterday"
            days < DAYS_NAMED -> "${days}d ago"
            else -> date(now, then, zone, locale)
        }
    }

    /** The day of [at] around [now]: "Today", "Yesterday", "Tomorrow", a weekday ("Tue") within a week, else the date. */
    fun day(now: Long, at: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val ahead = -daysFromThenToNow(now, at, zone)
        return when {
            ahead == 0L -> "Today"
            ahead == 1L -> "Tomorrow"
            ahead == -1L -> "Yesterday"
            ahead > -DAYS_NAMED && ahead < DAYS_NAMED -> WEEKDAY.withLocale(locale).format(Instant.ofEpochMilli(at).atZone(zone))
            else -> date(now, at, zone, locale)
        }
    }

    /** The clock time of [at]: "16:30", or "4 pm" / "4:30 pm" on a 12-hour clock. */
    fun time(at: Long, is24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = Instant.ofEpochMilli(at).atZone(zone)
        if (is24Hour) return CLOCK_24.format(t)
        val hour = if (t.hour % HALF_DAY == 0) HALF_DAY else t.hour % HALF_DAY
        val minute = if (t.minute == 0) "" else ":%02d".format(t.minute)
        return "$hour$minute ${if (t.hour < HALF_DAY) "am" else "pm"}"
    }

    /**
     * An event's when: "Now" while it runs, else its day and start ("Tue 4 pm", "Tomorrow 10:30");
     * an all-day event has no start to give, so only its day.
     */
    fun event(
        now: Long,
        begin: Long,
        end: Long,
        allDay: Boolean,
        is24Hour: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String = when {
        !allDay && now in begin until end -> "Now"
        allDay -> day(now, now.coerceIn(begin, maxOf(begin, end - 1)), zone, locale)
        else -> "${day(now, begin, zone, locale)} ${time(begin, is24Hour, zone)}"
    }

    private fun date(now: Long, at: Long, zone: ZoneId, locale: Locale): String {
        val sameYear = localDate(at, zone).year == localDate(now, zone).year
        return (if (sameYear) DAY_MONTH else DAY_MONTH_YEAR).withLocale(locale).format(Instant.ofEpochMilli(at).atZone(zone))
    }

    private fun daysFromThenToNow(now: Long, then: Long, zone: ZoneId) =
        ChronoUnit.DAYS.between(localDate(then, zone), localDate(now, zone))

    private fun localDate(at: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    private const val MINUTE_MS = 60_000L
    private const val MINUTES_PER_HOUR = 60L
    private const val HALF_DAY = 12

    /** Days within which a weekday name or "3d ago" is unambiguous. */
    private const val DAYS_NAMED = 7L

    private val WEEKDAY = DateTimeFormatter.ofPattern("EEE")
    private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM")
    private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy")
    private val CLOCK_24 = DateTimeFormatter.ofPattern("HH:mm")
}
