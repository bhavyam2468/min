package dev.bhavyam.min.modules.alarms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockRequestTest {

    private fun alarm(text: String) = ClockRequest.parse(text) as? ClockRequest.Alarm ?: error("not an alarm: $text")

    private fun timer(text: String) = ClockRequest.parse(text) as? ClockRequest.Timer ?: error("not a timer: $text")

    private fun assertAlarm(hour: Int, minute: Int, text: String) {
        val a = alarm(text)
        assertEquals(text, hour to minute, a.hour to a.minute)
    }

    @Test
    fun alarmsFromEverydayPhrasing() {
        assertAlarm(7, 0, "7am")
        assertAlarm(19, 0, "7 pm")
        assertAlarm(7, 0, "07:00")
        assertAlarm(7, 30, "7:30")
        assertAlarm(6, 0, "alarm 6")
        assertAlarm(6, 30, "wake me at 6:30")
        assertAlarm(7, 0, "alarm tomorrow 7")
        assertAlarm(6, 45, "set an alarm for 6:45 am")
        assertAlarm(0, 5, "12:05 am")
        assertAlarm(12, 0, "12pm")
    }

    @Test
    fun aBareNumberIsNeverATime() {
        assertNull(ClockRequest.parse("7"))
        assertNull(ClockRequest.parse("at 7"))
        assertNull(ClockRequest.parse("tomorrow 7"))
    }

    @Test
    fun impossibleTimesAreNotClaimed() {
        assertNull(ClockRequest.parse("13pm"))
        assertNull(ClockRequest.parse("0am"))
        assertNull(ClockRequest.parse("25:00"))
        assertNull(ClockRequest.parse("7:61"))
        assertNull(ClockRequest.parse("alarm 24"))
    }

    @Test
    fun timersFromEverydayPhrasing() {
        assertEquals(600, timer("10 min").seconds)
        assertEquals(600, timer("timer 10m").seconds)
        assertEquals(300, timer("5 minutes").seconds)
        assertEquals(5400, timer("1h 30m").seconds)
        assertEquals(5400, timer("1h30m").seconds)
        assertEquals(90, timer("90 seconds").seconds)
        assertEquals(5400, timer("1.5 hours").seconds)
        assertEquals(300, timer("set a timer for 5 minutes").seconds)
    }

    @Test
    fun aBareShortUnitIsNotATimer() {
        assertNull(ClockRequest.parse("10m"))
        assertNull(ClockRequest.parse("5h"))
        assertNull(ClockRequest.parse("90s"))
    }

    @Test
    fun timersStayWithinADay() {
        assertNull(ClockRequest.parse("0 min"))
        assertNull(ClockRequest.parse("25 hours"))
        assertEquals(24 * 3600, timer("24 hours").seconds)
    }

    @Test
    fun ordinaryQueriesAreLeftAlone() {
        for (q in listOf("whatsapp", "chrome", "10 apples", "5 km to mi", "12*7", "alarm", "timer")) assertNull(q, ClockRequest.parse(q))
    }

    @Test
    fun alarmLabelFollowsTheClockStyle() {
        assertEquals("7:00", ClockRequest.Alarm(7, 0).label(true))
        assertEquals("19:30", ClockRequest.Alarm(19, 30).label(true))
        assertTrue(ClockRequest.Alarm(19, 30).label(false).startsWith("7:30"))
    }

    @Test
    fun timerLabels() {
        assertEquals("10 min", ClockRequest.Timer(600).label())
        assertEquals("1 h 30 min", ClockRequest.Timer(5400).label())
        assertEquals("1 min 30 s", ClockRequest.Timer(90).label())
        assertEquals("45 s", ClockRequest.Timer(45).label())
    }
}
