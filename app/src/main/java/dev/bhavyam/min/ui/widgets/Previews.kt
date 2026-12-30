package dev.bhavyam.min.ui.widgets

import android.content.Context
import android.util.LruCache
import android.view.View
import android.widget.ImageView
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.widgets.PhoneWidgets
import dev.bhavyam.min.widgets.Pick
import java.util.concurrent.Executor

/**
 * Makes what the picker shows of each widget: min's own really there, and an app's as its app made it
 * for a picker, or else the picture it came with. They are made one at a time between frames, and only
 * while the list isn't flying past ([paused]); the last [KEPT] are kept.
 */
class Previews(private val context: Context, private val phone: PhoneWidgets, private val background: Executor, private val poster: View) {

    /** Shows the preview of a pick on its tile, unless the tile has moved on to another. */
    fun interface Tile {
        fun show(pick: Pick, preview: View)
    }

    private class Wanted(val pick: Pick, val tile: Tile)

    private val made = LruCache<String, View>(KEPT)
    private val waiting = ArrayDeque<Wanted>()
    private var theme: Theme? = null
    private val makeOne = Runnable {
        waiting.removeFirstOrNull()?.let(::make)
        next()
    }

    var paused = false
        set(value) {
            field = value
            next()
        }

    /** The preview of [pick] if it is there already; otherwise [tile] gets it as soon as it is made. */
    fun of(pick: Pick, tile: Tile): View? {
        waiting.removeAll { it.tile === tile }
        made[pick.key]?.let { return it }
        waiting += Wanted(pick, tile)
        next()
        return null
    }

    /** Lets go of everything, for a new look or because the picker closed. */
    fun clear(theme: Theme?) {
        this.theme = theme
        waiting.clear()
        made.evictAll()
    }

    private fun next() {
        poster.removeCallbacks(makeOne)
        if (!paused && waiting.isNotEmpty()) poster.postOnAnimation(makeOne)
    }

    private fun make(wanted: Wanted) {
        val theme = theme ?: return
        when (val pick = wanted.pick) {
            is Pick.Own -> {
                val own = pick.widget.create(context)
                own.bind(pick.state) {}
                own.applyTheme(theme)
                done(wanted, own.view)
            }
            is Pick.Phone -> phone.preview(context, pick.info, theme)?.let { done(wanted, it) } ?: loadPicture(wanted, pick)
        }
    }

    /** The picture the app shipped, or its icon. */
    private fun loadPicture(wanted: Wanted, pick: Pick.Phone) = background.execute {
        val density = context.resources.displayMetrics.densityDpi
        val picture = pick.info.loadPreviewImage(context, density) ?: pick.info.loadIcon(context, density) ?: return@execute
        poster.post { done(wanted, ImageView(context).apply { setImageDrawable(picture) }) }
    }

    private fun done(wanted: Wanted, preview: View) {
        made.put(wanted.pick.key, preview)
        wanted.tile.show(wanted.pick, preview)
    }

    private companion object {
        const val KEPT = 40
    }
}
