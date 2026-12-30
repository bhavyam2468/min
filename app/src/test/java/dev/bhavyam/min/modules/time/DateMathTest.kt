package dev.bhavyam.min.modules.time

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DateMathTest {
    /** A Wednesday. */
    private val today = LocalDate.of(2026, 12, 2)

    private fun answer(text: String) = DateMath.answer(text, today)

    private fun distance(text: String) = answer(text) as? DateAnswer.Distance ?: error("not a distance: $text")

    @Test
    fun daysUntilTheNextOccurrence() {
        assertEquals(23, distance("days until dec 25").days)
        assertTrue(distance("days until dec 25").upcoming)
        assertEquals(LocalDate.of(2027, 1, 1), distance("days until 1 jan").date)
        assertEquals(30, distance("days to jan 1").days)
        assertEquals(23, distance("how many days until december 25th?").days)
        assertEquals(LocalDate.of(2028, 12, 25), distance("days until dec 25 2028").date)
    }

    @Test
    fun daysSinceTheLastOccurrence() {
        val since = distance("days since 1 jan")
        assertEquals(335, since.days)
        assertFalse(since.upcoming)
        assertEquals(LocalDate.of(2026, 1, 1), since.date)
        assertEquals(LocalDate.of(2026, 12, 2), distance("days since dec 2").date)
        assertEquals(LocalDate.of(2026, 12, 1), distance("days since 1 dec").date)
    }

    @Test
    fun aLeapDayWaitsForALeapYear() {
        assertEquals(LocalDate.of(2028, 2, 29), distance("days until feb 29").date)
        assertEquals(LocalDate.of(2024, 2, 29), distance("days since feb 29").date)
    }

    @Test
    fun shiftingFromToday() {
        assertEquals(LocalDate.of(2027, 3, 12), (answer("100 days from today") as DateAnswer.Shifted).date)
        assertEquals(LocalDate.of(2026, 12, 16), (answer("2 weeks from now") as DateAnswer.Shifted).date)
        assertEquals(LocalDate.of(2026, 9, 2), (answer("3 months ago") as DateAnswer.Shifted).date)
        assertEquals(LocalDate.of(2027, 12, 2), (answer("1 year from today") as DateAnswer.Shifted).date)
    }

    @Test
    fun whatDayIsADate() {
        assertEquals(DayOfWeek.SATURDAY, (answer("what day is 4 july") as DateAnswer.Weekday).date.dayOfWeek)
        assertEquals(LocalDate.of(2026, 7, 4), (answer("what day is 4 july") as DateAnswer.Weekday).date)
        assertEquals(DayOfWeek.FRIDAY, (answer("what day is it on dec 25?") as DateAnswer.Weekday).date.dayOfWeek)
        assertEquals(LocalDate.of(2027, 7, 4), (answer("what day is july 4th 2027") as DateAnswer.Weekday).date)
        assertEquals(DayOfWeek.THURSDAY, (answer("what day is tomorrow") as DateAnswer.Weekday).date.dayOfWeek)
    }

    @Test
    fun notDatesAreLeftAlone() {
        for (q in listOf("days until", "days until xmas", "days until 31 feb", "what day is it", "what day is foo 4", "100 days", "100 min from now", "days", "5 dec", "12*7")) {
            assertNull(q, answer(q))
        }
    }
}
