package dev.bhavyam.min.tasks

import dev.bhavyam.min.MinApp
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.Checklist
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * The tasks as one result: found by "tasks" or "to do", each ticked off right in its row. What it does
 * is take a new one: the bar opens on "task ", with the list still beneath.
 */
class TaskList(private val tasks: Tasks) : SearchItem, Checklist {
    override val id = ID
    override val title = "Tasks"
    override val detail get() = tasks.left.let { if (it == 0) "Nothing to do" else "$it to do" }
    override val isLive get() = true
    override val keys = arrayOf(SearchKey(title), SearchKey("to do"), SearchKey("todo"), SearchKey("checklist"))
    override val actions = listOf(ItemAction("new", "New task", Icons.plus, opens = false) { context, _ -> MinApp.of(context).ui?.openSearch(NewTask.START) })
    override val checklist get() = this.takeIf { size > 0 }

    override val size get() = tasks.all.size
    override fun text(i: Int) = tasks.all[i].text
    override fun isDone(i: Int) = tasks.all[i].done != 0L
    override fun toggle(i: Int) = tasks.toggle(i)

    companion object {
        const val ID = "tasks"
    }
}
