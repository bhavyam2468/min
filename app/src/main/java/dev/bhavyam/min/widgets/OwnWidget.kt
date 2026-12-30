package dev.bhavyam.min.widgets

import android.content.Context
import android.view.View
import dev.bhavyam.min.ui.common.Themed

/**
 * A widget min draws itself. Modules offer theirs (`ModuleHost.widget`), the core its own. Its [kind]
 * is what the page saves, its [title] what it is called where widgets are picked.
 */
interface OwnWidget {
    val kind: String
    val title: String
    val spans: Spans

    fun create(context: Context): OwnWidgetView
}

/** One such widget, inside its card (which draws the surface and rounds the corners). */
interface OwnWidgetView : Themed {
    val view: View

    /** Held open: its pieces, where it has any, can be turned on and off by touching them. */
    var editing: Boolean
        get() = false
        set(_) = Unit

    /** Hands it its saved [state], and the way to save it anew. */
    fun bind(state: String, save: (String) -> Unit)

    /** Re-reads what it shows. */
    fun refresh()
}
