package dev.bhavyam.min.modules.websearch

import android.content.ActivityNotFoundException
import android.util.Log
import dev.bhavyam.min.apps.LaunchOptions
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.search.SearchProvider

/**
 * "Search the web / YouTube / Spotify…" for whatever was typed, for every enabled target in the
 * user's order. These are offers, not matches: they always come last, and lead only when nothing
 * on the phone matched.
 */
class FallbackProvider(private val targets: SearchTargets) : SearchProvider {

    /** One target's offer, reused across keystrokes with the query swapped in. */
    private inner class Offer(val target: SearchTarget) : SearchItem {
        var query = ""
        override val id = "search:${target.id}"
        override val title = "Search ${target.name}"
        override val shortTitle = target.name.replaceFirstChar { it.uppercaseChar() }
        override val keys = emptyArray<SearchKey>()
        override val actions = listOf(
            ItemAction(SEARCH, "Search", target.glyph) { context, source ->
                try {
                    context.startActivity(target.intent(query), LaunchOptions(source).bundle)
                } catch (e: ActivityNotFoundException) {
                    Log.w(TAG, "${target.name} no longer handles search", e)
                }
            },
        )
    }

    private val offers = HashMap<String, Offer>()

    override val category = Category("search", "Search")
    override val isAvailable get() = true
    /** Only populates the small offer icons on the bar, so keep it instant to avoid bar flicker. */
    override val isFast get() = true

    override fun query(query: Query, out: Hits) {
        for (target in targets.active) {
            val offer = offers.getOrPut(target.id) { Offer(target) }
            offer.query = query.text
            out.offer(offer)
        }
    }

    private companion object {
        const val SEARCH = "search"
        const val TAG = "min/websearch"
    }
}
