package dev.bhavyam.min.search

/**
 * A source of results. Adding a source is one implementation of this, registered by a module
 * (`ModuleHost.searchProvider`). [query] runs on the search thread on every keystroke: keep the data
 * in memory, load it in the background, replace it whole (in a `@Volatile` field) on the main thread,
 * and ask for a refresh when it changes.
 */
interface SearchProvider {
    val category: Category

    /** Whether it can answer right now (permission granted, switched on…). */
    val isAvailable: Boolean

    /**
     * Whether this source is cheap and compact enough to run immediately on 1–3 letter queries.
     * Broad catalogs (contacts, shortcuts, messages, settings, files…) stay false so typing the
     * first few letters only renders apps/offers instantly and waits for a short pause before
     * expanding into every source — preventing 20+ row layout thrash mid-word.
     */
    val isFast: Boolean get() = false

    /** Report what matches [query] (never called with an empty one) to [out]. */
    fun query(query: Query, out: Hits)

    /** The item with this [id], if this source can still find it without a query (what home groups show). */
    fun find(id: String): SearchItem? = null

    /** What it holds that says how something is right now (a level, a switch, the tasks): the widgets page offers these as cards. */
    val live: List<SearchItem> get() = emptyList()
}

/** A provider whose results are its [catalog], matched by name. */
abstract class CatalogProvider : SearchProvider {
    /** Everything it holds. */
    abstract val catalog: List<SearchItem>

    override fun query(query: Query, out: Hits) = out.matchAll(query, catalog)

    override fun find(id: String): SearchItem? {
        val all = catalog
        for (i in all.indices) if (all[i].id == id) return all[i]
        return null
    }

    override val live get() = catalog.filter { it.isLive }
}
