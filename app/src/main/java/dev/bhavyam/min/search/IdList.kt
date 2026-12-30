package dev.bhavyam.min.search

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException

/**
 * Results the user singled out, by id, in the order they did: the ones pinned to the empty search, the
 * ones hidden from it. Kept in the preferences under [key]; listeners hear of every change.
 */
class IdList(private val prefs: SharedPreferences, private val key: String) {

    @Volatile
    var ids: List<String> = read()
        private set

    private val listeners = ArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    operator fun contains(id: String) = id in ids

    /** Adds [id], or takes it off if it is there. */
    fun toggle(id: String) = set(if (id in ids) ids - id else ids + id)

    fun clear() = set(emptyList())

    private fun set(next: List<String>) {
        if (next == ids) return
        ids = next
        prefs.edit().putString(key, JSONArray(ids).toString()).apply()
        for (i in listeners.indices) listeners[i]()
    }

    private fun read(): List<String> = try {
        val array = JSONArray(prefs.getString(key, null) ?: "[]")
        List(array.length()) { array.getString(it) }
    } catch (_: JSONException) {
        emptyList()
    }
}
