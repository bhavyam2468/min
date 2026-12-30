package dev.bhavyam.min.modules.currency

import dev.bhavyam.min.core.Http
import dev.bhavyam.min.core.ModuleHost
import org.json.JSONException
import org.json.JSONObject

/**
 * Exchange rates against the US dollar, from a free no-key service. They are fetched at most once
 * a day, only once a currency question has been asked, and kept in the app's preferences so the
 * answers still work offline. Until there are rates there are no answers, and no complaint.
 * The table is read by search on its own thread and replaced whole on the main thread; only the
 * download runs in the background.
 */
internal class Rates(private val host: ModuleHost) {
    @Volatile private var table: Map<String, Double> = emptyMap()
    @Volatile private var fetchedAt = 0L
    private var attemptedAt = 0L
    private var busy = false

    init {
        fetchedAt = host.prefs.getLong(FETCHED_KEY, 0L)
        host.background.execute {
            val saved = host.prefs.getString(TABLE_KEY, null)?.let(::parse)
            host.main.post { if (saved != null && table.isEmpty()) table = saved }
        }
    }

    /** [amount] of [from] in [to], or null while either rate is unknown. */
    fun convert(amount: Double, from: String, to: String): Double? {
        val a = table[from] ?: return null
        val b = table[to] ?: return null
        return amount / a * b
    }

    /** Fetches fresh rates if the ones held are over a day old (and a recent try hasn't just failed). */
    @Synchronized
    fun refreshIfStale() {
        val now = System.currentTimeMillis()
        if (busy || now - fetchedAt < DAY_MS || now - attemptedAt < RETRY_MS) return
        busy = true
        attemptedAt = now
        host.background.execute {
            val body = Http.get(URL)
            val fresh = body?.let(::parse)
            host.main.post {
                synchronized(this) { busy = false }
                if (fresh == null) return@post
                table = fresh
                fetchedAt = System.currentTimeMillis()
                host.prefs.edit().putString(TABLE_KEY, body).putLong(FETCHED_KEY, fetchedAt).apply()
                host.refreshSearch()
            }
        }
    }

    private fun parse(json: String): Map<String, Double>? =
        try {
            val rates = JSONObject(json).getJSONObject("rates")
            HashMap<String, Double>(rates.length() * 2).also { found ->
                for (code in rates.keys()) found[code] = rates.getDouble(code)
            }
        } catch (_: JSONException) {
            null
        }

    private companion object {
        const val URL = "https://open.er-api.com/v6/latest/USD"
        const val TABLE_KEY = "currency_rates"
        const val FETCHED_KEY = "currency_fetched"
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val RETRY_MS = 15 * 60 * 1000L
    }
}
