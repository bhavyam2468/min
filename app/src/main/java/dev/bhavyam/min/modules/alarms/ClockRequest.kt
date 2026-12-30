package dev.bhavyam.min.modules.alarms

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * What a query asks the clock app to do: ring at a time of day, or count down a length of time.
 * Only phrasing that is clearly one or the other is claimed ("7am", "wake me at 6:30", "10 min",
 * "1h 30m"); a bare number is never a time, and a bare "5m" is never a timer.
 */
sealed interface ClockRequest {

    /** Ring at [hour]:[minute] (24-hour clock). */
    class Alarm(val hour: Int, val minute: Int) : ClockRequest {
        /** As the phone shows times: "7:00", or "7:00 AM" on a 12-hour clock. */
        fun label(is24Hour: Boolean): String =
            LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(if (is24Hour) "H:mm" else "h:mm a"))
    }

    /** Count down [seconds]. */
    class Timer(val seconds: Int) : ClockRequest {
        /** "10 min", "1 h 30 min", "1 min 30 s". */
        fun label(): String = buildString {
            val h = seconds / SECONDS_PER_HOUR
            val m = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
            val s = seconds % SECONDS_PER_MINUTE
            if (h > 0) append(h).append(" h ")
            if (m > 0) append(m).append(" min ")
            if (s > 0) append(s).append(" s ")
            setLength(length - 1)
        }
    }

    companion object {
        /** [text] is the normalized query. */
        fun parse(text: String): ClockRequest? {
            if (text.length > MAX_LENGTH || text.none(Char::isDigit)) return null // cheap no for every name typed
            return alarm(text) ?: timer(text)
        }

        private fun alarm(text: String): ClockRequest? {
            val m = ALARM.matchEntire(text) ?: return null
            val minute = m.groups[MINUTE]?.value?.toInt() ?: 0
            val meridiem = m.groups[MERIDIEM]?.value
            val said = m.groups[PHRASE] != null
            // Without "alarm" or "wake me", the time must look like one: 7:30, 7am.
            if (!said && m.groups[MINUTE] == null && meridiem == null) return null
            var hour = m.groupValues[HOUR].toInt()
            if (meridiem != null) {
                if (hour !in 1..12) return null
                hour = hour % 12 + if (meridiem == "pm") 12 else 0
            }
            if (hour > 23 || minute > 59) return null
            return Alarm(hour, minute)
        }

        private fun timer(text: String): ClockRequest? {
            val m = TIMER.matchEntire(text) ?: return null
            val parts = PART.findAll(m.groupValues[PARTS]).toList()
            // Without "timer", a lone number needs its unit spelled out: "10 min", not "10m".
            if (m.groups[PHRASE] == null && parts.size == 1 && parts[0].groupValues[UNIT].length == 1) return null
            val seconds = parts.sumOf { it.groupValues[AMOUNT].toDouble() * secondsPer(it.groupValues[UNIT][0]) }.roundToInt()
            return if (seconds in 1..MAX_TIMER_SECONDS) Timer(seconds) else null
        }

        private fun secondsPer(unit: Char) = when (unit) {
            'h' -> SECONDS_PER_HOUR
            'm' -> SECONDS_PER_MINUTE
            else -> 1
        }

        private const val MAX_LENGTH = 40
        private const val MAX_TIMER_SECONDS = 24 * 60 * 60

        private const val SECONDS_PER_MINUTE = 60
        private const val SECONDS_PER_HOUR = 60 * SECONDS_PER_MINUTE

        // Groups of ALARM.
        private const val PHRASE = 1
        private const val HOUR = 2
        private const val MINUTE = 3
        private const val MERIDIEM = 4

        // Groups of TIMER and PART.
        private const val PARTS = 2
        private const val AMOUNT = 1
        private const val UNIT = 2

        private val ALARM = Regex(
            """^(?:(set (?:an )?alarm|alarm|wake me(?: up)?)\s*)?(?:(?:for|at)\s+)?(?:tomorrow\s+)?(?:(?:for|at)\s+)?""" +
                """(\d{1,2})(?::(\d{2}))?\s*(am|pm)?(?:\s+alarm)?$""",
        )
        private const val PART_PATTERN = """(\d+(?:\.\d+)?)\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)(?![a-z])"""
        private val TIMER = Regex("""^((?:set (?:a |an )?)?timer(?: for)?\s+)?((?:$PART_PATTERN\s*(?:and\s+)?)+)$""")
        private val PART = Regex(PART_PATTERN)
    }
}
