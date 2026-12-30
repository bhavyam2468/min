package dev.bhavyam.min.modules.time

import dev.bhavyam.min.core.CopyAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** An answer about time or dates: the [title] is the answer, the [detail] says what it is the answer to. Enter copies the answer. */
internal class TimeItem(override val title: String, override val detail: String) : SearchItem {
    override val id = "answer:time"
    override val keys = emptyArray<SearchKey>()
    override val actions = listOf(CopyAction.of { title })

    companion object {
        /** "23:14", "Tokyo · Tue". */
        fun clock(place: Place, now: Instant, is24Hour: Boolean): TimeItem {
            val time = now.atZone(place.zone)
            val pattern = if (is24Hour) "H:mm" else "h:mm a"
            return TimeItem(
                time.format(DateTimeFormatter.ofPattern(pattern)),
                "${place.name} · ${time.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())}",
            )
        }

        fun of(answer: DateAnswer): TimeItem = when (answer) {
            is DateAnswer.Distance -> TimeItem(
                days(answer.days),
                (if (answer.upcoming) "until " else "since ") + date(answer.date),
            )
            is DateAnswer.Shifted -> TimeItem(date(answer.date), weekday(answer.date))
            is DateAnswer.Weekday -> TimeItem(weekday(answer.date), date(answer.date))
        }

        private fun days(n: Long) = when (n) {
            0L -> "Today"
            1L -> "1 day"
            else -> "$n days"
        }

        private fun date(date: LocalDate) = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

        private fun weekday(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    }
}
