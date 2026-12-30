package dev.bhavyam.min.modules.time

import java.time.LocalDate
import java.time.Month
import java.time.Year
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** What a question about dates comes to. */
internal sealed interface DateAnswer {
    /** [days] from today to [date] (until it, or since it: [upcoming]). */
    class Distance(val days: Long, val date: LocalDate, val upcoming: Boolean) : DateAnswer

    /** The date that is some time from today, or ago. */
    class Shifted(val date: LocalDate) : DateAnswer

    /** What day of the week [date] is. */
    class Weekday(val date: LocalDate) : DateAnswer
}

/**
 * Date questions, answered offline: "days until dec 25", "days since 1 jan", "100 days from today",
 * "2 weeks ago", "what day is 4 july". A date without a year means the next one for "until", the
 * last one for "since", and this year's for "what day". Anything not clearly one of these is
 * left alone.
 */
internal object DateMath {

    /** [text] is the normalized query. */
    fun answer(text: String, today: LocalDate): DateAnswer? {
        if ("day" !in text && !text[0].isDigit()) return null // cheap no for every name typed
        SHIFT.matchEntire(text)?.let { return shifted(it, today) }
        DISTANCE.matchEntire(text)?.let { return distance(it.groupValues[WHEN] != "since", it.groupValues[DATE], today) }
        WEEKDAY.matchEntire(text)?.let { return date(it.groupValues[1], today, Bias.THIS_YEAR)?.let(DateAnswer::Weekday) }
        return null
    }

    private fun shifted(m: MatchResult, today: LocalDate): DateAnswer? {
        val amount = m.groupValues[AMOUNT].toLong()
        val n = if (m.groupValues[DIRECTION] == "ago") -amount else amount
        return DateAnswer.Shifted(
            when (m.groupValues[UNIT]) {
                "day" -> today.plusDays(n)
                "week" -> today.plusWeeks(n)
                "month" -> today.plusMonths(n)
                else -> today.plusYears(n)
            },
        )
    }

    private fun distance(upcoming: Boolean, text: String, today: LocalDate): DateAnswer? {
        val date = date(text, today, if (upcoming) Bias.NEXT else Bias.LAST) ?: return null
        return DateAnswer.Distance(abs(ChronoUnit.DAYS.between(today, date)), date, upcoming)
    }

    private enum class Bias { NEXT, LAST, THIS_YEAR }

    private fun date(text: String, today: LocalDate, bias: Bias): LocalDate? {
        when (text) {
            "today" -> return today
            "tomorrow" -> return today.plusDays(1)
            "yesterday" -> return today.minusDays(1)
        }
        val m = DAY_MONTH.matchEntire(text) ?: return null
        val day = (m.groups[1] ?: m.groups[4])!!.value.toInt()
        val month = monthOf((m.groups[2] ?: m.groups[3])!!.value) ?: return null
        m.groups[YEAR]?.let { return validOrNull(day, month, it.value.toInt()) }
        return when (bias) {
            Bias.THIS_YEAR -> validOrNull(day, month, today.year)
            Bias.NEXT -> nearest(day, month, today, 1)
            Bias.LAST -> nearest(day, month, today, -1)
        }
    }

    /** The first year, going [step] from this one, in which the date exists and is not on the wrong side of today. */
    private fun nearest(day: Int, month: Month, today: LocalDate, step: Int): LocalDate? {
        for (i in 0..LEAP_GAP) {
            val found = validOrNull(day, month, today.year + i * step) ?: continue
            if (if (step > 0) !found.isBefore(today) else !found.isAfter(today)) return found
        }
        return null
    }

    private fun validOrNull(day: Int, month: Month, year: Int): LocalDate? =
        if (day in 1..month.length(Year.isLeap(year.toLong()))) LocalDate.of(year, month, day) else null

    /** "dec", "december", "sept": a month by the start of its English name (three letters at least). */
    private fun monthOf(word: String): Month? {
        if (word.length < MIN_MONTH_LETTERS) return null
        return MONTHS.firstOrNull { NAMES[it.ordinal].startsWith(word) }
    }

    private const val MIN_MONTH_LETTERS = 3

    /** A leap day comes round at most every eight years. */
    private const val LEAP_GAP = 8

    private val MONTHS = Month.values()
    private val NAMES = MONTHS.map { it.name.lowercase(Locale.ROOT) }

    // Groups of SHIFT.
    private const val AMOUNT = 1
    private const val UNIT = 2
    private const val DIRECTION = 3

    // Groups of DISTANCE.
    private const val WHEN = 1
    private const val DATE = 2

    // Group of DAY_MONTH (the day and month each have two, one per order).
    private const val YEAR = 5

    /** "100 days from today", "2 weeks from now", "3 months ago". */
    private val SHIFT = Regex("""^(\d{1,5}) (day|week|month|year)s? (from today|from now|ago)$""")

    /** "days until dec 25", "how many days since 1 jan". */
    private val DISTANCE = Regex("""^(?:how many )?days (?:left )?(until|till|to|since) (.+?)\s*\??$""")

    /** "what day is 4 july", "what day is it on dec 25". */
    private val WEEKDAY = Regex("""^what day(?: of the week)?(?: is| was| will be)?(?: it)?(?: on)? (.+?)\s*\??$""")

    /** "25 dec", "25th of december 2027", "dec 25, 2027". */
    private val DAY_MONTH = Regex("""^(?:(\d{1,2})(?:st|nd|rd|th)? (?:of )?([a-z]{3,9})|([a-z]{3,9}) (\d{1,2})(?:st|nd|rd|th)?)(?:,? (\d{4}))?$""")
}
