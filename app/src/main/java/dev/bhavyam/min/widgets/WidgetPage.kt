package dev.bhavyam.min.widgets

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import java.util.UUID

/**
 * The widgets page: its widgets in the order they flow. Kept in the preferences; listeners hear of
 * every change.
 */
class WidgetPage(private val prefs: SharedPreferences) {

    var all: List<Widget> = read()
        private set

    private val listeners = ArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Puts a new widget at the end. */
    fun add(what: What, w: Int, h: Int): Widget {
        val widget = Widget(UUID.randomUUID().toString(), what, w.coerceAtLeast(1), h.coerceAtLeast(1))
        set(all + widget)
        return widget
    }

    fun remove(key: String) = set(all.filter { it.key != key })

    /** The app of widget [id] was removed from the phone. */
    fun removePhone(id: Int) = set(all.filter { it.what != What.Phone(id) })

    /** The first time there is a page, [widgets] are on it to start with. */
    fun seedOnce(widgets: List<OwnWidget>) {
        if (!prefs.contains(KEY)) for (w in widgets) add(What.Own(w.kind, ""), w.spans.w, w.spans.h)
    }

    /** Moves the widget [key] so that it is at [toIndex] in the flow. */
    fun move(key: String, toIndex: Int) {
        val widget = all.firstOrNull { it.key == key } ?: return
        val next = (all - widget).toMutableList()
        next.add(toIndex.coerceIn(0, next.size), widget)
        set(next)
    }

    fun resize(key: String, w: Int, h: Int) =
        change(key) { it.copy(w = w.coerceAtLeast(1), h = h.coerceAtLeast(1)) }

    /** Saves a new [state] for one of min's own widgets. */
    fun update(key: String, state: String) = change(key) {
        val what = it.what
        if (what is What.Own) it.copy(what = what.copy(state = state)) else it
    }

    private inline fun change(key: String, edit: (Widget) -> Widget) =
        set(all.map { if (it.key == key) edit(it) else it })

    private fun set(next: List<Widget>) {
        if (next == all) return
        all = next
        prefs.edit().putString(KEY, JSONArray(next.map { it.toJson() }).toString()).apply()
        for (i in listeners.indices) listeners[i]()
    }

    private fun read(): List<Widget> = try {
        val array = JSONArray(prefs.getString(KEY, null) ?: "[]")
        List(array.length()) { Widget.fromJson(array.optJSONObject(it)) }.filterNotNull()
    } catch (_: JSONException) {
        emptyList()
    }

    private companion object {
        const val KEY = "widgets"
    }
}
