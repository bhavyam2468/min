package dev.bhavyam.min.names

import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchProvider

/**
 * Finds things by the names the user gave them. A name of a result is looked up again ([find]) only
 * when it matches, so it always does what that result does now, and a name whose result is gone
 * stays out of sight.
 */
class NamesProvider(
    private val names: Names,
    private val find: (String) -> SearchItem?,
) : SearchProvider {

    override val category = Category("names", "Named")
    override val isAvailable = true
    override val isFast = true

    @Volatile
    private var catalog: List<NamedItem> = build()

    init {
        names.addListener { catalog = build() }
    }

    private fun build() = names.all.map { NamedItem(it) }

    override fun query(query: Query, out: Hits) {
        val all = catalog
        for (i in all.indices) {
            val item = all[i]
            val score = Hits.scoreOf(query, item)
            if (score != FuzzyMatcher.NO_MATCH && resolved(item)) out.add(item, score)
        }
    }

    override fun find(id: String): SearchItem? {
        if (!id.startsWith(NamedItem.PREFIX)) return null
        return catalog.firstOrNull { it.id == id }?.takeIf(::resolved)
    }

    /** A name of a result is shown only while that result can still be found. */
    private fun resolved(item: NamedItem): Boolean {
        val target = item.name.target as? Names.Target.Item ?: return true
        item.about = find(target.id)
        return item.about != null
    }
}
