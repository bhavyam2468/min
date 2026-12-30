package dev.bhavyam.min.ui.studio

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import kotlin.math.abs

/**
 * The editor's only chrome: one small handle floating over home. Tap it and [tools] stack out of
 * it; tap it again, or touch home to edit, and they fold away. Drag the handle anywhere: it settles
 * on the nearer side edge and remembers where. It floats over home and never takes layout space,
 * so nothing on home moves because of it.
 */
@SuppressLint("ViewConstructor")
class ToolPuck(
    context: Context,
    private val settings: SettingsStore,
    private val prefs: SharedPreferences,
    private val tools: List<ToolButton>,
) : FrameLayout(context), Themed {

    private val d = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val handle = ToolButton(context, Icons.grip, null, "Tools", settings)
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = GONE
        tools.forEach { addView(it) }
    }

    /** Safe area (system bars, cutout) the handle stays inside. */
    private val safe = Rect()

    /** 0 → left edge · 1 → right edge; [fy] is how far down the safe area (0..1). */
    private var side = prefs.getInt(KEY_SIDE, 1)
    private var fy = prefs.getFloat(KEY_Y, DEFAULT_Y)

    private val x = Spring(PRECISION) { handle.translationX = it; placeRow() }
    private val y = Spring(PRECISION) { handle.translationY = it; placeRow() }
    private val open = Spring(OPEN_PRECISION) { applyOpen(it) }

    var isExpanded = false
        private set

    /** True when the puck is resting on the right edge (side trays should open to the left). */
    val isOnRight: Boolean get() = shownSide != 0

    /** Called whenever the puck expands or folds, so side trays stay in sync. */
    var onExpandChanged: ((Boolean) -> Unit)? = null

    /** Called when the tool column moves, so an open side tray can follow its button. */
    var onMoved: (() -> Unit)? = null

    private var held = false
    private val probe = RectF()

    /**
     * Keeps the handle off [blocks] (in this view's coordinates): if it sits on one, it moves to the
     * nearest clear spot — the other edge first, then up or down its own — without forgetting where
     * the user put it.
     */
    fun avoid(blocks: List<RectF>) {
        if (held || width == 0 || handle.width == 0) return
        fun clear(s: Int, f: Float): Boolean {
            val x = if (s == 0) minX() else maxX()
            val y = minY() + (maxY() - minY()) * f
            probe.set(x, y, x + handle.width, y + handle.height)
            return blocks.none { RectF.intersects(it, probe) }
        }
        val spots = ArrayList<Pair<Int, Float>>()
        spots += side to fy
        spots += (1 - side) to fy
        for (i in 1..AVOID_STEPS) {
            val d = i / AVOID_STEPS.toFloat()
            for (s in intArrayOf(side, 1 - side)) {
                if (fy - d >= 0f) spots += s to fy - d
                if (fy + d <= 1f) spots += s to fy + d
            }
        }
        val (s, f) = spots.firstOrNull { clear(it.first, it.second) } ?: return
        val tx = if (s == 0) minX() else maxX()
        val ty = minY() + (maxY() - minY()) * f
        if (tx == x.target && ty == y.target) return
        shownSide = s
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        x.animateTo(tx, spec)
        y.animateTo(ty, spec)
    }

    /** The edge the handle is on right now (it may have stepped aside from [side]). */
    private var shownSide = side

    init {
        addView(handle, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        handle.setOnTouchListener(HandleTouch())
        setOnApplyWindowInsetsListener { _, insets ->
            val p = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            safe.set(p.left, p.top, p.right, p.bottom)
            post { settle(animate = false) }
            insets
        }
    }

    fun expand(on: Boolean) {
        if (isExpanded == on) return
        isExpanded = on
        if (on) row.visibility = VISIBLE
        handle.feel(if (on) Haptic.Open else Haptic.Close)
        open.animateTo(if (on) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        onExpandChanged?.invoke(on)
    }

    /** Re-applies spacing after an optional tool button's visibility changed. */
    fun syncTools() {
        val gap = (Globals.Space.TOOL_GAP * d).toInt()
        var first = true
        for (t in tools) {
            if (t.visibility == GONE) continue
            (t.layoutParams as LinearLayout.LayoutParams).topMargin = if (first) 0 else gap
            first = false
        }
        row.requestLayout()
    }

    /** Visual bounds of one [tool] button in this view's coordinates, for anchoring a side tray. */
    fun toolBounds(tool: View, out: RectF) {
        val left = row.translationX + tool.left
        val top = row.translationY + tool.top
        out.set(left, top, left + tool.width, top + tool.height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) settle(animate = false)
    }

    override fun applyTheme(theme: Theme) {
        handle.applyTheme(theme)
        for (t in tools) t.applyTheme(theme)
        syncTools()
    }

    // ------------------------------------------------------------------ placement

    private fun minX() = safe.left + EDGE * d
    private fun maxX() = width - safe.right - EDGE * d - handle.width
    private fun minY() = safe.top + EDGE * d
    private fun maxY() = height - safe.bottom - EDGE * d - handle.height

    /** To the remembered edge and height. */
    private fun settle(animate: Boolean) {
        if (width == 0 || handle.width == 0) return
        shownSide = side
        val tx = if (side == 0) minX() else maxX()
        val ty = minY() + (maxY() - minY()) * fy
        if (animate) {
            val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
            x.animateTo(tx, spec)
            y.animateTo(ty, spec)
        } else {
            x.snapTo(tx)
            y.snapTo(ty)
        }
    }

    /**
     * The tools stack in a column above the handle (below it when it sits in the top half),
     * lined up with the handle's outer edge.
     */
    private fun placeRow() {
        val gap = Globals.Space.TOOL_GAP * d
        val up = handle.translationY + handle.height / 2f > height / 2f
        row.gravity = if (shownSide == 0) Gravity.LEFT else Gravity.RIGHT
        row.translationX = if (shownSide == 0) handle.translationX else handle.translationX + handle.width - row.width
        val slide = (1f - open.value) * SLIDE * d * (if (up) 1f else -1f)
        row.translationY = slide + if (up) handle.translationY - row.height - gap else handle.translationY + handle.height + gap
        onMoved?.invoke()
    }

    private fun applyOpen(v: Float) {
        row.alpha = v.coerceIn(0f, 1f)
        val s = OPEN_SCALE_FROM + (1f - OPEN_SCALE_FROM) * v
        for (t in tools) {
            t.scaleX = s
            t.scaleY = s
        }
        placeRow()
        if (v <= 0f && !isExpanded) row.visibility = GONE
    }

    /** Tap: open or close. Drag: carry the handle; let go and it settles on the nearer edge. */
    private inner class HandleTouch : OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0f
        private var startY = 0f
        private var dragging = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = handle.translationX
                    startY = handle.translationY
                    dragging = false
                    held = true
                    handle.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && abs(dx) + abs(dy) > touchSlop) {
                        dragging = true
                        handle.isPressed = false
                        expand(false)
                    }
                    if (dragging) {
                        x.snapTo(startX + dx)
                        y.snapTo((startY + dy).coerceIn(minY(), maxY()))
                    }
                }
                MotionEvent.ACTION_UP -> {
                    held = false
                    handle.isPressed = false
                    if (dragging) drop() else {
                        handle.feel(Haptic.Step)
                        expand(!isExpanded)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    held = false
                    handle.isPressed = false
                    if (dragging) drop()
                }
            }
            return true
        }

        private fun drop() {
            side = if (handle.translationX + handle.width / 2f < width / 2f) 0 else 1
            val span = maxY() - minY()
            fy = if (span > 0f) ((handle.translationY - minY()) / span).coerceIn(0f, 1f) else DEFAULT_Y
            prefs.edit().putInt(KEY_SIDE, side).putFloat(KEY_Y, fy).apply()
            settle(animate = true)
        }
    }

    private companion object {
        const val KEY_SIDE = "studio_puck_side"
        const val KEY_Y = "studio_puck_y"
        /** Starts low on the right, under the thumb. */
        const val DEFAULT_Y = 0.82f
        const val EDGE = 16f
        const val SLIDE = 16f
        const val OPEN_SCALE_FROM = 0.85f
        const val PRECISION = 0.5f
        const val OPEN_PRECISION = 0.001f
        const val AVOID_STEPS = 10
    }
}
