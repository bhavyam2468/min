package dev.bhavyam.min.search

import android.content.SharedPreferences
import org.json.JSONException
import org.json.JSONObject

/** Keeps [Usage] in the app's preferences as one JSON value, written in the background on every change. */
class UsageStore(private val prefs: SharedPreferences) : Usage.Store {

    override fun load(into: Usage) {
        val raw = prefs.getString(KEY, null)
        if (raw == null) {
            importLastUsed(into)
            return
        }
        try {
            val json = JSONObject(raw)
            decode(json.optJSONObject(ITEMS), into.items)
            json.optJSONObject(QUERIES)?.let { o -> for (q in o.keys()) decode(o.optJSONObject(q), into.queries.getOrPut(q) { HashMap() }) }
            json.optJSONObject(ACTIONS)?.let { o -> for (id in o.keys()) decode(o.optJSONObject(id), into.actions.getOrPut(id) { HashMap() }) }
        } catch (_: JSONException) {
            // A corrupt store only costs what search had learned; start fresh.
        }
    }

    override fun save(from: Usage) {
        val json = JSONObject()
            .put(ITEMS, encode(from.items))
            .put(QUERIES, JSONObject().also { o -> from.queries.forEach { (q, m) -> o.put(q, encode(m)) } })
            .put(ACTIONS, JSONObject().also { o -> from.actions.forEach { (id, m) -> o.put(id, encode(m)) } })
        prefs.edit().putString(KEY, json.toString()).apply()
    }

    private fun encode(map: Map<String, Usage.Decaying>) = JSONObject().also { o ->
        map.forEach { (k, d) -> o.put(k, JSONObject().put(VALUE, d.value.toDouble()).put(STAMP, d.stamp)) }
    }

    private fun decode(o: JSONObject?, into: HashMap<String, Usage.Decaying>) {
        if (o == null) return
        for (k in o.keys()) {
            val d = o.optJSONObject(k) ?: continue
            into[k] = Usage.Decaying(d.optDouble(VALUE, 0.0).toFloat(), d.optLong(STAMP))
        }
    }

    /** Earlier versions kept only "when each app was last launched": carry it over as one use each. */
    private fun importLastUsed(into: Usage) {
        val raw = prefs.getString(LEGACY_KEY, null) ?: return
        try {
            val json = JSONObject(raw)
            for (k in json.keys()) {
                val t = json.getLong(k)
                into.items[Usage.APP_PREFIX + k] = Usage.Decaying(1f, t)
            }
        } catch (_: JSONException) {
            return
        }
        save(into)
        prefs.edit().remove(LEGACY_KEY).apply()
    }

    private companion object {
        const val KEY = "usage"
        const val LEGACY_KEY = "last_used"
        const val ITEMS = "items"
        const val QUERIES = "queries"
        const val ACTIONS = "actions"
        const val VALUE = "v"
        const val STAMP = "t"
    }
}
