package dev.bhavyam.min.ui.studio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore

/**
 * A strip that branches sideways out of one of the tools in [ToolPuck], inward from the edge the
 * puck rests on, and springs open and shut. What it holds is up to the tray ([fill]); where it sits,
 * how it scrolls when long, and how it moves are the same for every tray.
 */
@SuppressLint("ViewConstructor")
abstract class SideTray(context: Context, protected val settings: SettingsStore) : FrameLayout(context) {

    protected val d = resources.displayMetrics.density
    private val safe = Rect()
    private val anchor = RectF()

    /** Whether it opens to the left of its button (the puck is on the right). */
    protected var openLeft = true
        private set

    protected val strip = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val scroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(strip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    private val open = Spring(OPEN_PRECISION) { applyOpen(it) }

    var isOpen = false
        private set

    init {
        visibility = GONE
        clipChildren = false
        clipToPadding = false
        addView(scroll, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        setOnApplyWindowInsetsListener { _, insets ->
            val p = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            safe.set(p.left, p.top, p.right, p.bottom)
            place()
            insets
        }
    }

    /** Puts what the tray holds into [strip], nearest the button first on whichever side it opens. */
    protected abstract fun fill()

    /** Open or fold the strip beside [anchorRect] (in parent coordinates), extending inward. */
    fun show(show: Boolean, anchorRect: RectF? = null, puckOnRight: Boolean = openLeft) {
        if (anchorRect != null) anchor.set(anchorRect)
        openLeft = puckOnRight
        if (isOpen == show) {
            if (show) place()
            return
        }
        isOpen = show
        if (show) {
            rebuild()
            visibility = VISIBLE
            post { place() }
        }
        open.animateTo(if (show) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    /** Follow the anchor if the puck repositions while open. */
    fun follow(anchorRect: RectF, puckOnRight: Boolean) {
        anchor.set(anchorRect)
        openLeft = puckOnRight
        if (visibility == VISIBLE) place()
    }

    /** Fills the strip again, scrolled so the end nearest the button shows. */
    protected fun rebuild() {
        strip.removeAllViews()
        fill()
        post {
            place()
            if (openLeft) scroll.fullScroll(HorizontalScrollView.FOCUS_RIGHT) else scroll.scrollTo(0, 0)
        }
    }

    /** Lays [view] next in the strip, a tool's gap from the one before. */
    protected fun addToStrip(view: View) {
        val lp = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            if (strip.childCount > 0) marginStart = (Globals.Space.TOOL_GAP * d).toInt()
        }
        strip.addView(view, lp)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        place()
    }

    /** Position the strip horizontally beside its button, clamped inside the safe area. */
    private fun place() {
        if (width == 0 || anchor.isEmpty) return
        val gap = Globals.Space.TOOL_GAP * d
        val edge = EDGE * d
        val maxW = if (openLeft) {
            (anchor.left - gap - (safe.left + edge)).toInt().coerceAtLeast(0)
        } else {
            (width - safe.right - edge - (anchor.right + gap)).toInt().coerceAtLeast(0)
        }
        val lp = scroll.layoutParams as LayoutParams
        val desiredW = minOf(strip.measuredWidth.takeIf { it > 0 } ?: maxW, maxW)
        if (lp.width != desiredW && desiredW > 0) {
            lp.width = desiredW
            scroll.layoutParams = lp
        }
        val w = scroll.width.takeIf { it > 0 } ?: desiredW
        val h = scroll.height.takeIf { it > 0 } ?: (Globals.Space.TOOL * d).toInt()
        val slide = (1f - open.value) * SLIDE * d * (if (openLeft) 1f else -1f)
        val tx = if (openLeft) anchor.left - gap - w else anchor.right + gap
        val ty = (anchor.centerY() - h / 2f).coerceIn(safe.top + edge, (height - safe.bottom - edge - h).coerceAtLeast(safe.top + edge))
        scroll.translationX = tx + slide
        scroll.translationY = ty
    }

    private fun applyOpen(v: Float) {
        scroll.alpha = v.coerceIn(0f, 1f)
        val s = OPEN_SCALE_FROM + (1f - OPEN_SCALE_FROM) * v
        scroll.scaleX = s
        scroll.scaleY = s
        place()
        if (v <= 0f && !isOpen) visibility = GONE
    }

    private companion object {
        const val EDGE = 16f
        const val SLIDE = 14f
        const val OPEN_SCALE_FROM = 0.85f
        const val OPEN_PRECISION = 0.001f
    }
}
