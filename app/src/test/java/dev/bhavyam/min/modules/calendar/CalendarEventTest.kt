package dev.bhavyam.min.modules.calendar

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarEventTest {
    @Test fun allDayEventsStayOnTheirDateInEveryZone() {
        val utcMidnight = ZonedDateTime.of(2026, 12, 5, 0, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        for (name in listOf("Pacific/Auckland", "America/Los_Angeles", "Asia/Kolkata")) {
            val zone = ZoneId.of(name)
            val local = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(CalendarEvent.localMidnight(utcMidnight, zone)), zone)
            assertEquals(name, "2026-12-05T00:00", local.toLocalDateTime().toString())
        }
    }
}
