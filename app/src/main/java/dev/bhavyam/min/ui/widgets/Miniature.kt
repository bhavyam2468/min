package dev.bhavyam.min.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Outline
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import kotlin.math.roundToInt

/** A widget laid out at its real size and shown smaller, as it will look on the page. It can be seen, not touched. */
@SuppressLint("ViewConstructor")
class Miniature(context: Context, private val settings: SettingsStore) : ViewGroup(context) {

    private var realW = 0f
    private var realH = 0f
    private var scale = 1f
    private var corner = 0f
    private var empty = 0

    /** The widget appears once it is made: 0 … 1. */
    private val shown = Spring(PRECISION) { p -> getChildAt(0)?.alpha = p.coerceIn(0f, 1f) }

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, minOf(corner, view.height / 2f))
        }
        clipToOutline = true
    }

    /** Makes room for a widget [w] × [h] px at [scale]; until [show] it is a blank card. */
    fun reserve(w: Float, h: Float, scale: Float, theme: Theme) {
        realW = w
        realH = h
        this.scale = scale
        corner = theme.radiusSurface * scale
        empty = theme.surface
        removeAllViews()
        setBackgroundColor(empty)
        invalidateOutline()
        requestLayout()
    }

    /** Shows [widget]; [bare] ones (an app's) have no card behind them. */
    fun show(widget: View, bare: Boolean, animate: Boolean) {
        (widget.parent as? ViewGroup)?.removeView(widget)
        addView(widget)
        setBackgroundColor(if (bare) 0 else empty)
        shown.snapTo(if (animate) 0f else 1f)
        if (animate) shown.animateTo(1f, settings.spring(SettingsRegistry.RESULTS_MOTION))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        getChildAt(0)?.measure(
            MeasureSpec.makeMeasureSpec(realW.roundToInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(realH.roundToInt(), MeasureSpec.EXACTLY),
        )
        setMeasuredDimension((realW * scale).roundToInt(), (realH * scale).roundToInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val widget = getChildAt(0) ?: return
        widget.pivotX = 0f
        widget.pivotY = 0f
        widget.scaleX = scale
        widget.scaleY = scale
        widget.layout(0, 0, widget.measuredWidth, widget.measuredHeight)
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    private companion object {
        const val PRECISION = 0.002f
    }
}
