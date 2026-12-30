package dev.bhavyam.min.clock

import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * What each clock piece reads, at a given moment. Pure, so it can be
 * tested off the device.
 */
object ClockText {

    private const val HALF_DAY = 12
    private const val CENTURY = 100
    private const val UNKNOWN = "–°"

    /** How many forms [field] has (tapping a piece steps through them). */
    fun forms(field: Field) = when (field) {
        Field.Hour -> 5
        Field.Minute -> 5
        Field.AmPm -> 2
        Field.Weekday -> 6
        Field.Day -> 2
        Field.Month -> 7
        Field.Year -> 3
        Field.Text -> 1
        Field.Weather -> 4
    }

    /** The piece's text at [t]. 12/24 h follows [is24]; am/pm reads empty in 24 h, and the weather a dash until [sky] is known. */
    fun piece(p: Piece, t: LocalDateTime, is24: Boolean, locale: Locale, sky: Sky? = null): String = when (p.field) {
        Field.Hour -> {
            val h = if (is24) t.hour else hour12(t)
            when (p.form) {
                0 -> h.toString()
                1 -> pad(h)
                else -> worded(ClockWords.of(h), p.form, locale)
            }
        }
        Field.Minute -> when (p.form) {
            0 -> pad(t.minute)
            1 -> t.minute.toString()
            else -> worded(ClockWords.minutes(t.minute), p.form, locale)
        }
        Field.AmPm -> if (is24) "" else (if (t.hour < HALF_DAY) "am" else "pm").let { if (p.form == 1) it.uppercase(locale) else it }
        Field.Weekday -> cased(t.dayOfWeek.getDisplayName(if (p.form % 2 == 0) TextStyle.SHORT else TextStyle.FULL, locale), p.form / 2, locale)
        Field.Day -> if (p.form == 1) pad(t.dayOfMonth) else t.dayOfMonth.toString()
        Field.Month -> when (p.form) {
            2 -> t.monthValue.toString()
            else -> {
                // 0 Nov · 1 November · 3 NOV · 4 NOVEMBER · 5 nov · 6 november
                val full = p.form == 1 || p.form == 4 || p.form == 6
                val case = when (p.form) { 3, 4 -> 1; 5, 6 -> 2; else -> 0 }
                cased(t.month.getDisplayName(if (full) TextStyle.FULL else TextStyle.SHORT, locale), case, locale)
            }
        }
        Field.Year -> when (p.form) {
            1 -> pad(t.year % CENTURY)
            2 -> "’" + pad(t.year % CENTURY)
            else -> t.year.toString()
        }
        Field.Text -> p.text
        // 0 24° · 1 Rain · 2 24° Rain · 3 Rain at 5
        Field.Weather -> if (sky == null) UNKNOWN else when (p.form) {
            1 -> sky.word
            2 -> "${sky.degrees(locale)} ${sky.word}"
            3 -> sky.next(t) { clockTime(it, is24) }
            else -> sky.degrees(locale)
        }
    }

    /** A time in passing: "17:30", or "5:30", and on the hour just "5". */
    private fun clockTime(t: LocalDateTime, is24: Boolean) = when {
        is24 -> "${t.hour}:${pad(t.minute)}"
        t.minute == 0 -> "${hour12(t)}"
        else -> "${hour12(t)}:${pad(t.minute)}"
    }

    private fun hour12(t: LocalDateTime) = (t.hour + HALF_DAY - 1) % HALF_DAY + 1

    private fun pad(n: Int) = if (n < 10) "0$n" else n.toString()

    /** 2 five · 3 Five · 4 FIVE. */
    private fun worded(word: String, form: Int, locale: Locale) = when (form) {
        3 -> word.replaceFirstChar { it.titlecase(locale) }
        4 -> word.uppercase(locale)
        else -> word
    }

    /** 0 as given · 1 UPPER · 2 lower. */
    private fun cased(s: String, case: Int, locale: Locale) = when (case) {
        1 -> s.uppercase(locale)
        2 -> s.lowercase(locale)
        else -> s
    }
}
