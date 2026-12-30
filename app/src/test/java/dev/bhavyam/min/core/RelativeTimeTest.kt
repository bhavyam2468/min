package dev.bhavyam.min.core

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeTimeTest {
    private val zone = ZoneId.of("UTC")
    private val en = Locale.ENGLISH

    /** Wednesday 2 December 2026, 12:00. */
    private val now = at(2026, 12, 2, 12, 0)

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()
    private fun ago(then: Long) = RelativeTime.ago(now, then, zone, en)
    private fun day(then: Long) = RelativeTime.day(now, then, zone, en)

    @Test fun agoWithinTheDay() {
        assertEquals("just now", ago(now - 30_000))
        assertEquals("5m ago", ago(at(2026, 12, 2, 11, 55)))
        assertEquals("2h ago", ago(at(2026, 12, 2, 10, 0)))
        assertEquals("just now", ago(now + 60_000 * 5))
    }

    @Test fun agoAcrossDays() {
        assertEquals("yesterday", ago(at(2026, 12, 1, 23, 0)))
        assertEquals("3d ago", ago(at(2026, 11, 29, 9, 0)))
        assertEquals("25 Nov", ago(at(2026, 11, 25, 9, 0)))
        assertEquals("3 Nov 2025", ago(at(2025, 11, 3, 9, 0)))
    }

    @Test fun dayNames() {
        assertEquals("Today", day(at(2026, 12, 2, 18, 0)))
        assertEquals("Tomorrow", day(at(2026, 12, 3, 8, 0)))
        assertEquals("Yesterday", day(at(2026, 12, 1, 8, 0)))
        assertEquals("Fri", day(at(2026, 12, 4, 8, 0)))
        assertEquals("Mon", day(at(2026, 11, 30, 8, 0)))
        assertEquals("20 Dec", day(at(2026, 12, 20, 8, 0)))
    }

    @Test fun clockTimes() {
        assertEquals("4 pm", RelativeTime.time(at(2026, 12, 2, 16, 0), false, zone))
        assertEquals("4:30 pm", RelativeTime.time(at(2026, 12, 2, 16, 30), false, zone))
        assertEquals("12 am", RelativeTime.time(at(2026, 12, 2, 0, 0), false, zone))
        assertEquals("12:05 pm", RelativeTime.time(at(2026, 12, 2, 12, 5), false, zone))
        assertEquals("16:30", RelativeTime.time(at(2026, 12, 2, 16, 30), true, zone))
    }

    @Test fun events() {
        fun event(begin: Long, end: Long, allDay: Boolean = false, is24: Boolean = false) = RelativeTime.event(now, begin, end, allDay, is24, zone, en)
        assertEquals("Now", event(at(2026, 12, 2, 11, 30), at(2026, 12, 2, 12, 30)))
        assertEquals("Tomorrow 10:30", event(at(2026, 12, 3, 10, 30), at(2026, 12, 3, 11, 0), is24 = true))
        assertEquals("Fri 4 pm", event(at(2026, 12, 4, 16, 0), at(2026, 12, 4, 17, 0)))
        assertEquals("Today", event(at(2026, 12, 2, 0, 0), at(2026, 12, 3, 0, 0), allDay = true))
        assertEquals("Tomorrow", event(at(2026, 12, 3, 0, 0), at(2026, 12, 4, 0, 0), allDay = true))
        assertEquals("Yesterday 9 am", event(at(2026, 12, 1, 9, 0), at(2026, 12, 1, 10, 0)))
    }
}
