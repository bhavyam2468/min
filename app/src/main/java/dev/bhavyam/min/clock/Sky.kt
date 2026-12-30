package dev.bhavyam.min.clock

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * One reading of the weather: degrees Celsius and WMO weather [code] now, the codes of the [hours]
 * from [from] on, and when the [suns] rise and set (rise, set, rise, set…), all by the phone's own clock.
 */
data class Sky(
    val at: Long,
    val celsius: Float,
    val code: Int,
    val from: LocalDateTime,
    val hours: List<Int>,
    val suns: List<LocalDateTime>,
) {
    /** "24°", in the degrees [locale]'s country counts in. */
    fun degrees(locale: Locale): String {
        val value = if (locale.country in FAHRENHEIT) celsius * 9f / 5f + 32f else celsius
        return "${value.roundToInt()}°"
    }

    /** The sky in a word. */
    val word get() = when (code) {
        0, 1 -> "Clear"
        2 -> "Some cloud"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 71..77, 85, 86 -> "Snow"
        in 95..99 -> "Storm"
        else -> "Rain"
    }

    /** What comes next worth knowing: rain within [SOON_HOURS] (or it ending), else the sun's next rise or set. */
    fun next(now: LocalDateTime, time: (LocalDateTime) -> String): String {
        val here = ChronoUnit.HOURS.between(from, now).toInt()
        val wet = isWet(code)
        if (here >= 0) for (i in here + 1..minOf(here + SOON_HOURS, hours.lastIndex)) {
            if (isWet(hours[i]) != wet) {
                val hour = time(from.plusHours(i.toLong()))
                return if (wet) "Dry at $hour" else "${copy(code = hours[i]).word} at $hour"
            }
        }
        val k = suns.indexOfFirst { it.isAfter(now) }
        return if (k < 0) word else "${if (k % 2 == 0) "Sunrise" else "Sunset"} ${time(suns[k])}"
    }

    fun encode(): String = JSONObject().put(AT, at).put(NOW, celsius.toDouble()).put(CODE, code).put(FROM, from.toString())
        .put(HOURS, JSONArray(hours)).put(SUNS, JSONArray(suns.map { it.toString() })).toString()

    companion object {
        private const val SOON_HOURS = 8
        private val FAHRENHEIT = setOf("US", "BS", "BZ", "KY", "LR", "PW", "FM", "MH")

        private const val AT = "at"
        private const val NOW = "c"
        private const val CODE = "code"
        private const val FROM = "from"
        private const val HOURS = "hours"
        private const val SUNS = "suns"

        private fun isWet(code: Int) = code > 48

        fun parse(raw: String): Sky? = reading {
            val o = JSONObject(raw)
            Sky(
                o.getLong(AT), o.getDouble(NOW).toFloat(), o.getInt(CODE), LocalDateTime.parse(o.getString(FROM)),
                o.getJSONArray(HOURS).let { a -> List(a.length(), a::getInt) },
                o.getJSONArray(SUNS).let { a -> List(a.length()) { LocalDateTime.parse(a.getString(it)) } },
            )
        }

        /** Open-Meteo's forecast, read at [at] (ms); it comes in the place's time and is turned to the time in [zone]. */
        fun fromForecast(raw: String, at: Long, zone: ZoneId): Sky? = reading {
            val o = JSONObject(raw)
            val shift = zone.rules.getOffset(Instant.ofEpochMilli(at)).totalSeconds - o.getLong("utc_offset_seconds")
            fun time(array: JSONArray, i: Int) = LocalDateTime.parse(array.getString(i)).plusSeconds(shift)
            val current = o.getJSONObject("current")
            val hourly = o.getJSONObject("hourly")
            val codes = hourly.getJSONArray("weather_code")
            val daily = o.getJSONObject("daily")
            val rises = daily.getJSONArray("sunrise")
            val sets = daily.getJSONArray("sunset")
            Sky(
                at, current.getDouble("temperature_2m").toFloat(), current.getInt("weather_code"),
                time(hourly.getJSONArray("time"), 0),
                List(codes.length()) { codes.optInt(it) },
                (0 until rises.length()).flatMap { listOf(time(rises, it), time(sets, it)) },
            )
        }

        /** The latitude and longitude of the best match in Open-Meteo's place search. */
        fun place(raw: String): Pair<Double, Double>? = reading {
            JSONObject(raw).optJSONArray("results")?.optJSONObject(0)?.let { it.getDouble("latitude") to it.getDouble("longitude") }
        }

        private inline fun <T> reading(read: () -> T?): T? = try {
            read()
        } catch (_: JSONException) {
            null
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
