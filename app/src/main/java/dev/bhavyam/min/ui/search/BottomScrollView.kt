package dev.bhavyam.min.ui.search

import android.content.Context
import android.widget.ScrollView

/**
 * A viewport-filling scroll view whose content is bottom-gravity: short lists sit on the bottom
 * edge by layout alone. When content is taller than the viewport, it stays anchored to the bottom
 * (the best matches) until the user scrolls away, and re-anchors on every new result set.
 *
 * Both edges fade the rows out as they leave, so a scrolling list looks like it goes somewhere.
 * Each fade grows with how far there is to scroll that way: at rest on the best match the bottom
 * fade is gone, and the best match sits crisp on the category label.
 */
open class BottomScrollView(context: Context) : ScrollView(context) {

    private var anchored = true

    /** How tall it was laid out last (0: never). */
    private var tall = 0

    init {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
    }

    private val maxScroll get() = ((getChildAt(0)?.height ?: 0) - (height - paddingTop - paddingBottom)).coerceAtLeast(0)

    /** New content: show its bottom. */
    fun anchorToBottom() {
        anchored = true
        requestLayout()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val wasAnchored = anchored
        val wasAt = scrollY
        super.onLayout(changed, l, t, r, b)
        // Its bottom edge is what holds still: more or less room is gained or lost at the top.
        val grown = if (tall == 0) 0 else b - t - tall
        tall = b - t
        if (wasAnchored) scrollTo(0, maxScroll) else if (grown != 0) scrollTo(0, (wasAt - grown).coerceIn(0, maxScroll))
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        anchored = t >= maxScroll
    }
}
