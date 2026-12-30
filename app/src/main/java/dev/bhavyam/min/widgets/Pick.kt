package dev.bhavyam.min.widgets

import android.appwidget.AppWidgetProviderInfo
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.SearchKey

/** Something to put on the widgets page, starting [w] by [h] cells. [key] tells it from every other. */
sealed class Pick(val key: String, val title: String, val w: Int, val h: Int) {
    private val name = SearchKey(title)

    fun matches(query: String) = FuzzyMatcher.score(query, name) != FuzzyMatcher.NO_MATCH

    /** One of min's own, starting from [state]. */
    class Own(val widget: OwnWidget, val state: String = "", title: String = widget.title, w: Int = widget.spans.w, h: Int = widget.spans.h) :
        Pick("${widget.kind} $state", title, w, h)

    /** An app's. */
    class Phone(val info: AppWidgetProviderInfo, title: String, w: Int, h: Int) :
        Pick("${info.provider.flattenToShortString()} ${info.profile}", title, w, h)
}

/** Whoever makes some widgets (min, or an app), and what they are. */
class Maker(val name: String, val picks: List<Pick>) {
    private val key = SearchKey(name)

    /** What of it [query] finds: all of it by its own name, else the widgets with a matching one; null if nothing. */
    fun matching(query: String): Maker? {
        if (query.isEmpty() || FuzzyMatcher.score(query, key) != FuzzyMatcher.NO_MATCH) return this
        val found = picks.filter { it.matches(query) }
        return if (found.isEmpty()) null else Maker(name, found)
    }
}
