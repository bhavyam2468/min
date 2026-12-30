package dev.bhavyam.min.tasks

import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore

/**
 * The tasks in search: the list, found by name, and a task being written ("task buy milk") on top
 * with the list beneath it, so what was added shows at once.
 */
class TasksProvider(tasks: Tasks, private val settings: SettingsStore) : SearchProvider {
    override val category = Category("tasks", "Tasks")
    override val isAvailable get() = settings[SettingsRegistry.SEARCH_TASKS]
    override val isFast = true

    private val list = TaskList(tasks)
    private val writing = NewTask(tasks)

    override fun query(query: Query, out: Hits) {
        if (writing.read(query.text)) {
            out.add(writing, Hits.ANSWER)
            out.add(list, UNDER_WRITING)
            return
        }
        val score = Hits.scoreOf(query, list)
        if (score != FuzzyMatcher.NO_MATCH) out.add(list, score)
    }

    override fun find(id: String): SearchItem? = list.takeIf { id == TaskList.ID }

    override val live = listOf(list)

    companion object {
        /** A whole tier below what is being written: however often the list is opened, Enter adds the task. */
        internal const val UNDER_WRITING = Hits.ANSWER - FuzzyMatcher.TIER
    }
}
