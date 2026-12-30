package dev.bhavyam.min.clock

import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockWordsTest {

    private fun says(field: Field, hour: Int, minute: Int, is24: Boolean = false) = (0 until ClockText.forms(field)).map {
        ClockText.piece(Piece(field, form = it), LocalDateTime.of(2026, 12, 30, hour, minute), is24, Locale.ENGLISH)
    }

    @Test
    fun hoursAndMinutesGoThroughNumbersThenWords() {
        assertEquals(listOf("5", "05", "five", "Five", "FIVE"), says(Field.Hour, 17, 46))
        assertEquals(listOf("46", "46", "forty-six", "Forty-six", "FORTY-SIX"), says(Field.Minute, 17, 46))
        assertEquals(listOf("05", "5", "five", "Five", "FIVE"), says(Field.Minute, 17, 5))
        assertEquals("twenty-three", says(Field.Hour, 23, 0, is24 = true)[2])
        assertEquals("o’clock", says(Field.Minute, 7, 0)[2])
    }

    @Test
    fun everyMinuteHasWordsAndOnlyTwoOfThemAreJoined() {
        for (n in 0..59) assertEquals("$n", n > 20 && n % 10 != 0, '-' in ClockWords.of(n))
        assertEquals("thirty", ClockWords.of(30))
        assertEquals("fifty-nine", ClockWords.of(59))
    }

    @Test
    fun onlyBigLinesThatTellTheTimeMayOverlap() {
        assertTrue(LineGap.mayOverlap(true, 100f, true, 80f, 100f))
        assertFalse(LineGap.mayOverlap(false, 16f, true, 100f, 100f))
        assertFalse(LineGap.mayOverlap(true, 20f, true, 100f, 100f))
        assertEquals(50f, LineGap.pitch(50f, true, 2f, 70f, 100f), 0f)
        assertTrue(LineGap.pitch(50f, false, 4f, 70f, 16f) > 74f)
        assertEquals(120f, LineGap.pitch(120f, false, 4f, 70f, 16f), 0f)
    }
}
