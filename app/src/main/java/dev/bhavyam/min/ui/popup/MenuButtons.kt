package dev.bhavyam.min.ui.popup

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed

/**
 * What a held thing offers, as buttons that slide out from behind it: a glyph and a word each,
 * side by side and lined up to the side the thing is on ([ButtonFlow]), with nothing behind them but
 * the dark ([bare]). Press one and it lights;
 * slide and the light moves with the finger, ticking at each; let go to do the one under it, or
 * between them to do nothing. Each moves on a spring of its own, set off by the one before it, so
 * how fast they follow and how much they bounce is all the user's feel.
 */
@SuppressLint("ViewConstructor")
class MenuButtons(
    context: Context,
    private val settings: SettingsStore,
    private val onChoose: (MenuOption, View) -> Unit,
) : ViewGroup(context), Themed {

    private val buttons = ArrayList<Button>()
    private var options: List<MenuOption> = emptyList()
    private var theme: Theme? = null
    private var held = NONE

    /** What was held, in this view: they start out behind it, and show only past its edge. */
    private val from = RectF()

    /** Whether they stand clear of it. With no room for that they stand over it, and simply fade in. */
    private var clear = true

    /** They stand on the dark; where nothing is dark behind them, each needs a surface of its own. */
    var bare = true

    /** They stand above it, so the lowest is the nearest and comes first. */
    private var above = true

    init {
        clipChildren = false
    }

    fun bind(options: List<MenuOption>) {
        this.options = options
        while (buttons.size < options.size) buttons += Button().also { b -> theme?.let(b::applyTheme); addView(b) }
        for (i in buttons.indices) {
            buttons[i].visibility = if (i < options.size) VISIBLE else GONE
            if (i < options.size) buttons[i].bind(options[i])
        }
        held = NONE
    }

    /**
     * Stands the buttons by [from] (what was held, in this view), lined up to its [side], inside
     * [safe]: above it if they fit there, else below, else as low as they can go.
     */
    fun place(from: RectF, side: Int, safe: RectF) {
        val t = theme ?: return
        val gap = t.dp(Globals.Space.POPUP_GAP)
        val tall = t.dp(Globals.Space.POPUP_ROW)
        val room = safe.width()
        val widths = FloatArray(options.size) { minOf(buttons[it].wanted(), room) }
        val flow = ButtonFlow.of(widths, room, gap, side)
        val height = flow.rows * tall + (flow.rows - 1) * gap
        // Bare, it is the glyphs and words that line up with what was held, not the room around them.
        val bleed = if (bare) t.dp(Globals.Space.POPUP_ROW_PAD) else 0f
        val x = when (side) {
            0 -> from.left - bleed
            1 -> from.centerX() - flow.width / 2f
            else -> from.right + bleed - flow.width
        }.coerceIn(safe.left - bleed, maxOf(safe.left - bleed, safe.right + bleed - flow.width))
        val apart = t.dp(Globals.Space.POPUP_APART)
        above = from.top - apart - height >= safe.top
        val y = if (above) from.top - apart - height else minOf(from.bottom + apart, safe.bottom - height).coerceAtLeast(safe.top)
        this.from.set(from)
        clear = y + height <= from.top || y >= from.bottom
        for (i in options.indices) {
            val left = x + flow.x[i]
            val top = y + flow.row[i] * (tall + gap)
            buttons[i].box.set(left, top, left + widths[i], top + tall)
            // The next row up (or down) follows the one before it.
            buttons[i].turn = if (above) options.lastIndex - i else i
        }
        requestLayout()
    }

    /** Out they come, the nearest first. */
    fun comeOut() {
        for (i in options.indices) if (buttons[i].turn == 0) buttons[i].go(1f)
    }

    /** Back behind it, all together. */
    fun goBack() {
        for (i in options.indices) buttons[i].go(0f)
    }

    /** Behind it at once. */
    fun hide() {
        for (b in buttons) b.out.snapTo(0f)
    }

    /** [b] is well on its way: the next one sets off. */
    private fun follow(b: Button) {
        for (i in options.indices) if (buttons[i].turn == b.turn + 1 && buttons[i].out.target == 0f) buttons[i].go(1f)
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (!clear) return super.drawChild(canvas, child, drawingTime)
        val save = canvas.save()
        if (above) canvas.clipRect(-width.toFloat(), -height.toFloat(), 2f * width, from.top) else canvas.clipRect(-width.toFloat(), from.bottom, 2f * width, 2f * height)
        val more = super.drawChild(canvas, child, drawingTime)
        canvas.restoreToCount(save)
        return more
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        for (b in buttons) b.applyTheme(theme)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in options.indices) buttons[i].apply { layout(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt()) }
    }

    // ---------------------------------------------------------------- press, slide, let go

    /** Whether a button is at ([x], [y]). */
    fun has(x: Float, y: Float) = at(x, y) != NONE

    fun touch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> reach(at(e.x, e.y))
            MotionEvent.ACTION_UP -> {
                val i = held
                reach(NONE)
                if (i != NONE) buttons[i].performClick()
            }
            MotionEvent.ACTION_CANCEL -> reach(NONE)
        }
    }

    private fun at(x: Float, y: Float): Int {
        for (i in options.indices) if (buttons[i].box.contains(x, y)) return i
        return NONE
    }

    private fun reach(i: Int) {
        if (i == held) return
        buttons.getOrNull(held)?.light(false)
        buttons.getOrNull(i)?.light(true)
        if (i != NONE) feel(Haptic.Step)
        held = i
    }

    /** One option: its glyph, then what it says. */
    private inner class Button : View(context), Themed {
        val box = RectF()
        var turn = 0
        private var option: MenuOption? = null
        private var icon: IconDrawable? = null
        private var said: CharSequence = ""
        private val words = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shape = RectF()
        private var idle = 0
        private var lit = 0
        private var radius = 0f
        private var pad = 0f
        private var gap = 0f
        private var iconSize = 0f
        private val light = Spring(PRECISION) { invalidate() }

        /** 0 behind what was held … 1 in its own place. */
        val out: Spring = Spring(PRECISION) { p ->
            // Behind it, a button is within its width as far as it can be, so it comes from it and not from beside it.
            val spare = maxOf(0f, (from.width() - box.width()) / 2f)
            val startX = box.centerX().coerceIn(from.centerX() - spare, from.centerX() + spare)
            translationX = (startX - box.centerX()) * (1f - p)
            translationY = (from.centerY() - box.centerY()) * (1f - p)
            // It gets solid as it gets past the edge.
            val past = if (!clear) p else if (above) (from.top - box.top - translationY) / box.height() else (box.bottom + translationY - from.bottom) / box.height()
            alpha = past.coerceIn(0f, 1f)
            if (p > NEXT && isOut) follow(this)
        }

        /** On its way out, or there. */
        private var isOut = false

        fun go(to: Float) {
            isOut = to > 0f
            out.animateTo(to, settings.spring(SettingsRegistry.POPUP_MOTION))
        }

        init {
            setOnClickListener { v ->
                option?.let {
                    feel(Haptic.Do)
                    onChoose(it, v)
                }
            }
        }

        fun bind(option: MenuOption) {
            this.option = option
            contentDescription = option.label
            icon = IconDrawable(option.glyph)
            light.snapTo(0f)
            theme?.let(::applyTheme)
        }

        fun light(on: Boolean) = light.animateTo(if (on) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))

        fun wanted() = 2 * pad + iconSize + gap + words.measureText(option?.label.orEmpty())

        override fun applyTheme(theme: Theme) {
            words.typeface = theme.regular
            words.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, theme.sp(Globals.Type.POPUP), resources.displayMetrics)
            words.color = theme.text
            icon?.style(theme.text)
            idle = theme.surface2
            lit = theme.primary.soft
            radius = theme.radiusSurface
            pad = theme.dp(Globals.Space.POPUP_ROW_PAD)
            gap = theme.dp(Globals.Space.POPUP_ICON_GAP)
            iconSize = theme.dp(Globals.Space.POPUP_ICON)
            fit()
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = fit()

        private fun fit() {
            val room = width - 2 * pad - iconSize - gap
            said = if (room > 0f) TextUtils.ellipsize(option?.label.orEmpty(), words, room + 1f, TextUtils.TruncateAt.END) else ""
        }

        override fun onDraw(canvas: Canvas) {
            shape.set(0f, 0f, width.toFloat(), height.toFloat())
            val on = light.value.coerceIn(0f, 1f)
            fill.color = if (bare) Theme.withAlpha(lit, on) else Theme.mix(idle, lit, on)
            val r = minOf(radius, height / 2f)
            if (!bare || on > 0f) canvas.drawRoundRect(shape, r, r, fill)
            val top = (height - iconSize) / 2f
            icon?.setBounds(pad.toInt(), top.toInt(), (pad + iconSize).toInt(), (top + iconSize).toInt())
            icon?.draw(canvas)
            canvas.drawText(said, 0, said.length, pad + iconSize + gap, (height - words.ascent() - words.descent()) / 2f, words)
        }
    }

    private companion object {
        const val PRECISION = 0.002f
        const val NONE = -1

        /** How far one is on its way when the next sets off. */
        const val NEXT = 0.18f
    }
}
