package dev.bhavyam.min.clock

import android.content.SharedPreferences
import android.os.Handler
import dev.bhavyam.min.core.Http
import java.net.URLEncoder
import java.time.ZoneId
import java.util.concurrent.Executor

/**
 * The weather where the user said, for the clock's weather piece. Asked of Open-Meteo (free, no
 * account), which is sent the city's name and nothing else, and only while a piece showing it is on
 * the clock. The last reading is kept, so it is there at once after a restart.
 */
class Weather(private val prefs: SharedPreferences, private val background: Executor, private val main: Handler) {

    /** The city of the last reading: what typing one starts from. */
    var city = prefs.getString(CITY, null).orEmpty()
        private set
    private var sky: Sky? = prefs.getString(READING, null)?.let(Sky::parse)
    private var askedCity = ""
    private var askedAt = 0L
    private val listeners = ArrayList<() -> Unit>()

    /** What is known about [wanted] now, or null; asks for news when that is old. */
    fun at(wanted: String): Sky? {
        if (wanted.isBlank()) return null
        val now = System.currentTimeMillis()
        val known = sky?.takeIf { wanted == city && now - it.at < KEPT_MS }
        val due = known == null || now - known.at > FRESH_MS
        if (due && (askedCity != wanted || now - askedAt > RETRY_MS)) ask(wanted, now)
        return known
    }

    private fun ask(wanted: String, now: Long) {
        askedCity = wanted
        askedAt = now
        background.execute {
            val place = Http.get(PLACES + URLEncoder.encode(wanted, "UTF-8"))?.let(Sky::place) ?: return@execute
            val news = Http.get(FORECAST.format(place.first, place.second))?.let { Sky.fromForecast(it, now, ZoneId.systemDefault()) } ?: return@execute
            main.post {
                if (askedCity != wanted) return@post
                city = wanted
                sky = news
                prefs.edit().putString(CITY, wanted).putString(READING, news.encode()).apply()
                for (i in listeners.indices) listeners[i]()
            }
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    private companion object {
        const val CITY = "weather_city"
        const val READING = "weather_reading"
        const val PLACES = "https://geocoding-api.open-meteo.com/v1/search?count=1&name="
        const val FORECAST = "https://api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s" +
            "&current=temperature_2m,weather_code&hourly=weather_code&daily=sunrise,sunset&forecast_days=2&timezone=auto"

        /** News is asked for after this long; without any, the last is shown up to [KEPT_MS]; a failed try waits [RETRY_MS]. */
        const val FRESH_MS = 40 * 60_000L
        const val KEPT_MS = 6 * 3_600_000L
        const val RETRY_MS = 5 * 60_000L
    }
}
