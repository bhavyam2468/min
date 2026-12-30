package dev.bhavyam.min.clock

import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ClockSpecTest {

    private val t = LocalDateTime.of(2026, 11, 25, 20, 5)
    private fun text(p: Piece, is24: Boolean = false) = ClockText.piece(p, t, is24, Locale.ENGLISH)

    @Test fun caseIsAFormNotAMeaning() {
        val forms = (0 until ClockText.forms(Field.Month)).map { text(Piece(Field.Month, form = it)) }
        assertEquals(listOf("Nov", "November", "11", "NOV", "NOVEMBER", "nov", "november"), forms)
        val days = (0 until ClockText.forms(Field.Weekday)).map { text(Piece(Field.Weekday, form = it)) }
        assertEquals(listOf("Wed", "Wednesday", "WED", "WEDNESDAY", "wed", "wednesday"), days)
    }

    @Test fun timeFollows12And24Hours() {
        assertEquals("8", text(Piece(Field.Hour)))
        assertEquals("08", text(Piece(Field.Hour, form = 1)))
        assertEquals("20", text(Piece(Field.Hour), is24 = true))
        assertEquals("05", text(Piece(Field.Minute)))
        assertEquals("pm", text(Piece(Field.AmPm)))
        assertEquals("", text(Piece(Field.AmPm), is24 = true))
    }

    @Test fun movingSplitsAndJoinsLines() {
        val one = ClockSpec(listOf(listOf(Piece(Field.Hour), Piece(Field.Minute), Piece(Field.Day))))
        val split = one.move(0, 1, 1, 0, newLine = true)
        assertEquals(listOf(listOf(Field.Hour, Field.Day), listOf(Field.Minute)), split.lines.map { l -> l.map { it.field } })
        val back = split.move(1, 0, 0, 1, newLine = false)
        assertEquals(listOf(listOf(Field.Hour, Field.Minute, Field.Day)), back.lines.map { l -> l.map { it.field } })
        val reordered = one.move(0, 0, 0, 3, newLine = false)
        assertEquals(listOf(Field.Minute, Field.Day, Field.Hour), reordered.lines[0].map { it.field })
    }

    @Test fun neverMoreThanMaxLines() {
        var s = ClockSpec(listOf(listOf(Piece(Field.Hour))))
        repeat(6) { s = s.insert(Piece(Field.Text, text = "x"), s.lines.size, 0, newLine = true) }
        assertEquals(ClockSpec.MAX_LINES, s.lines.size)
    }

    @Test
    fun lineSpacingIsFoundByWhatItIsNotByItsPlace() {
        for (i in ClockSpec.LEADING.indices) assertEquals(i, ClockSpec.leadingOf(ClockSpec.LEADING[i]))
        assertEquals(1.05f, ClockSpec.LEADING[ClockSpec.DEFAULT.leading], 0f)
        assertEquals(0.85f, ClockSpec.LEADING[ClockSpec.leadingOf(0.86f)], 0f)
    }

    @Test
    fun letterSpacingReachesFarButSmallPrintOnlySoFar() {
        for (i in ClockSpec.TRACKING.indices) assertEquals(i, ClockSpec.trackingOf(ClockSpec.TRACKING[i]))
        assertEquals(0f, ClockSpec.TRACKING[ClockSpec.DEFAULT.tracking], 0f)
        val closest = 0
        assertEquals(-0.2f, ClockSpec.letterSpacing(closest, share = 1f), 0f)
        assertEquals(-0.04f, ClockSpec.letterSpacing(closest, share = 0.2f), 0f)
        assertEquals(0.24f, ClockSpec.letterSpacing(ClockSpec.TRACKING.lastIndex, share = 0.2f), 0f)
    }
}
