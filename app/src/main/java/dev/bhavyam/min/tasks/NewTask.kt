package dev.bhavyam.min.tasks

import dev.bhavyam.min.MinApp
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * A task being written ("task buy milk", "todo call mom"): Enter adds it to the tasks, and the bar
 * waits for the next one with the list, now holding it, in sight.
 */
class NewTask(private val tasks: Tasks) : SearchItem {
    override val id = "tasks:new"
    override var title = ""
        private set
    override val detail get() = if (tasks.has(title)) "In your tasks" else "New task"
    override val keys = emptyArray<SearchKey>()
    override val actions = listOf(ItemAction("add", "Add task", Icons.task, opens = false) { context, _ ->
        tasks.add(title)
        MinApp.of(context).ui?.openSearch(START)
    })

    /** Whether [typed] writes a task ("task …", "todo …", "to do …"); if so, this item now holds it. */
    fun read(typed: String): Boolean {
        val match = PREFIX.find(typed) ?: return false
        title = typed.substring(match.range.last + 1).trim()
        return title.isNotEmpty()
    }

    companion object {
        /** What starts a task in the bar. */
        const val START = "task "

        private val PREFIX = Regex("""^(?:task|todo|to do|to-do)\s+""", RegexOption.IGNORE_CASE)
    }
}
