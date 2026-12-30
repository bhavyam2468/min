package dev.bhavyam.min.tasks

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Calendar

/**
 * The user's tasks, in the order they were written. A ticked task stays (struck through, so a slip
 * of the finger is undone by touching it again) until the day is over, then it is gone. Kept in the
 * preferences; [listeners] hear of every change.
 */
class Tasks(private val prefs: SharedPreferences) {

    /** [done] is when it was ticked (ms since the epoch), or 0 while it is still to do. */
    class Task(val text: String, val done: Long)

    @Volatile
    private var stored: List<Task> = read()

    /** When today ends: then the tasks ticked today go. */
    @Volatile
    private var dayEnds = 0L

    /** Every task still shown: all still to do, and those ticked today. */
    val all: List<Task>
        get() {
            if (System.currentTimeMillis() >= dayEnds) {
                val today = startOfDay(0)
                dayEnds = startOfDay(1)
                stored.filter { it.done == 0L || it.done >= today }.let { if (it.size != stored.size) write(it) }
            }
            return stored
        }

    private val listeners = ArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    /** How many are still to do. */
    val left get() = all.count { it.done == 0L }

    /** Whether every line of [text] is a task still to do. */
    fun has(text: String) = linesOf(text).let { lines -> lines.isNotEmpty() && lines.all { line -> all.any { it.done == 0L && it.text == line } } }

    /** Each line of [text] becomes a task (one already to do isn't written twice). */
    fun add(text: String) {
        val fresh = linesOf(text).filter { line -> all.none { it.done == 0L && it.text == line } }
        if (fresh.isEmpty()) return
        save(all + fresh.map { Task(it, 0L) })
    }

    /** Ticks task [i] of [all], or unticks it. */
    fun toggle(i: Int) {
        val task = all.getOrNull(i) ?: return
        save(stored.toMutableList().also { it[i] = Task(task.text, if (task.done == 0L) System.currentTimeMillis() else 0L) })
    }

    private fun save(tasks: List<Task>) {
        write(tasks)
        for (i in listeners.indices) listeners[i]()
    }

    private fun write(tasks: List<Task>) {
        stored = tasks
        val array = JSONArray()
        for (t in tasks) array.put(JSONObject().put(TEXT, t.text).put(DONE, t.done))
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private fun read(): List<Task> = try {
        val array = JSONArray(prefs.getString(KEY, null) ?: return emptyList())
        List(array.length()) { array.getJSONObject(it).let { o -> Task(o.getString(TEXT), o.optLong(DONE)) } }
    } catch (_: JSONException) {
        emptyList()
    }

    private companion object {
        const val KEY = "tasks"
        const val TEXT = "text"
        const val DONE = "done"

        /** Bullets and boxes people start list lines with ("- milk", "• eggs", "[ ] bread"). */
        val MARKER = Regex("""^\s*(?:[-*•]|\[ ?]|\d+[.)])\s*""")

        fun linesOf(text: String) = text.lineSequence().map { it.replace(MARKER, "").trim() }.filter { it.isNotEmpty() }.toList()

        /** Midnight at the start of the day [days] from today. */
        fun startOfDay(days: Int): Long = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, days)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
