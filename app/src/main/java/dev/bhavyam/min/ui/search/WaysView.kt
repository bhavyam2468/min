package dev.bhavyam.min.ui.search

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
import android.view.ViewConfiguration
import android.view.ViewGroup
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.PressDrawable
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A result's ways (Call, WhatsApp, Copy…) as even tiles, each its glyph over its name. They share
 * one row while each can stay [Globals.Space.WAY_MIN_WIDTH] wide, and wrap into more even rows after
 * that, so a name is never squeezed out. One highlight sits behind the way Enter would use,
 * stretching as it travels between tiles and gathering cleanly on arrival; the tiles' ink follows
 * it, and a chosen tile reacts right before launch.
 */
@SuppressLint("ViewConstructor")
class WaysView(context: Context, private val settings: SettingsStore) : ViewGroup(context) {

    /** A way was chosen, by tap or by letting go of a slide (an index into the bound actions). */
    var onWay: ((Int) -> Unit)? = null

    private val tiles = ArrayList<Tile>()
    private var count = 0
    private var theme: Theme? = null
    private val idle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var radius = 0f
    private var gap = 0
    private var minWidth = 0
    private var columns = 1

    /** Where the highlight is, as a (fractional) tile index. */
    private val at = Spring(PRECISION) { inkTiles(); invalidate() }

    /** Signed slide stretch (-1 … 1) while dragging across tiles; gathers back to 0 on arrival. */
    private val slideStretch = Spring(PRECISION) { invalidate() }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastSlideX = 0f
    private var lastSlideTime = 0L
    private var smoothedSpeed = 0f
    private var sliding = false
    private var lastTick = -1

    init {
        setWillNotDraw(false)
        clipChildren = false
        slideStretch.snapTo(0f)
    }

    /** Show [actions] with [pick] highlighted; [glide] moves the highlight there instead of placing it. */
    fun bind(actions: List<ItemAction>, pick: Int, glide: Boolean) {
        if (!sameAs(actions)) {
            while (tiles.size < actions.size) tiles += Tile(tiles.size)
            removeAllViews()
            for (i in actions.indices) {
                tiles[i].resetPress()
                tiles[i].bind(actions[i].label, actions[i].glyph)
                addView(tiles[i])
            }
            count = actions.size
            theme?.let(::applyTheme)
        }
        val target = pick.coerceIn(0, maxOf(0, count - 1)).toFloat()
        if (glide) at.animateTo(target, spec()) else {
            at.snapTo(target)
            slideStretch.snapTo(0f)
        }
        inkTiles()
    }

    /** Snaps any in-flight tile press or slide stretch cleanly when a row is recycled. */
    fun resetPress() {
        sliding = false
        smoothedSpeed = 0f
        slideStretch.snapTo(0f)
        for (i in 0 until count) tiles[i].resetPress()
    }

    private fun spec() = settings.spring(SettingsRegistry.CONTROL_MOTION)

    private fun sameAs(actions: List<ItemAction>): Boolean {
        if (actions.size != count) return false
        for (i in actions.indices) if (tiles[i].label != actions[i].label) return false
        return true
    }

    fun applyTheme(theme: Theme) {
        this.theme = theme
        radius = theme.radiusInner
        idle.color = Theme.withAlpha(theme.text, Globals.Alpha.IDLE)
        lit.color = theme.primary.soft
        gap = theme.dp(Globals.Space.WAY_GAP).toInt()
        minWidth = theme.dp(Globals.Space.WAY_MIN_WIDTH).toInt()
        for (i in 0 until count) tiles[i].applyTheme(theme)
        inkTiles()
        requestLayout()
    }

    /** Each tile's ink is quiet, turning to the accent's as the highlight reaches it: the picked way is always the clearest. */
    private fun inkTiles() {
        val t = theme ?: return
        val v = at.value
        for (i in 0 until count) tiles[i].ink(Theme.mix(t.muted, t.primary.ink, (1f - abs(v - i)).coerceIn(0f, 1f)))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        columns = if (count == 0) 1 else ((w + gap) / (minWidth + gap)).coerceIn(1, count)
        val rows = (count + columns - 1) / columns
        // Rows share the tiles out evenly (7 at 4 a row is 4 + 3, never 6 + 1).
        columns = if (rows == 0) 1 else (count + rows - 1) / rows
        val tileW = ((w - gap * (columns - 1)) / columns).coerceAtLeast(0)
        var tileH = 0
        for (i in 0 until count) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(tileW, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
            tileH = getChildAt(i).measuredHeight
        }
        setMeasuredDimension(w, if (rows == 0) 0 else rows * tileH + (rows - 1) * gap)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until count) {
            val c = getChildAt(i)
            val x = (i % columns) * (c.measuredWidth + gap)
            val y = (i / columns) * (c.measuredHeight + gap)
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (count > 0) {
            for (i in 0 until count) {
                val c = getChildAt(i)
                box.set(c.left.toFloat(), c.top.toFloat(), c.right.toFloat(), c.bottom.toFloat())
                canvas.drawRoundRect(box, radius, radius, idle)
            }
            val v = at.value.coerceIn(0f, (count - 1).toFloat())
            val lo = v.toInt()
            val hi = minOf(lo + 1, count - 1)
            val f = v - lo
            val a = getChildAt(lo)
            val b = getChildAt(hi)
            val left = a.left + (b.left - a.left) * f
            val top = a.top + (b.top - a.top) * f
            val right = a.right + (b.right - a.right) * f
            val bottom = a.bottom + (b.bottom - a.bottom) * f

            val signedStretch = if (sliding) slideStretch.value else stretchForVelocity(at.velocity)
            val tileW = right - left
            val tileH = bottom - top
            val sameRow = lo / columns == hi / columns
            if (sameRow && abs(signedStretch) > STRETCH_EPSILON) {
                val extra = tileW * abs(signedStretch) * MAX_STRETCH_SHARE
                val lead = extra * LEAD_SHARE
                val trail = extra - lead
                val l = (left - if (signedStretch > 0f) trail else lead).coerceAtLeast(0f)
                val r = (right + if (signedStretch > 0f) lead else trail).coerceAtMost(width.toFloat())
                val pinch = tileH * abs(signedStretch) * WAIST_PINCH_SHARE
                box.set(l, top + pinch, r, bottom - pinch)
            } else {
                box.set(left, top, right, bottom)
            }
            canvas.drawRoundRect(box, radius, radius, lit)
        }
        super.dispatchDraw(canvas)
    }

    // ---------------------------------------------------------------- sliding across the tiles

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                lastSlideX = e.x
                lastSlideTime = e.eventTime
                smoothedSpeed = 0f
                sliding = false
            }
            MotionEvent.ACTION_MOVE -> if (count > 1 && (abs(e.x - downX) > touchSlop || (columns < count && abs(e.y - downY) > touchSlop))) {
                sliding = true
                lastTick = at.value.roundToInt()
                lastSlideX = e.x
                lastSlideTime = e.eventTime
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!sliding) return e.actionMasked == MotionEvent.ACTION_DOWN
        val v = indexAt(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dt = (e.eventTime - lastSlideTime).coerceAtLeast(1L)
                val dx = e.x - lastSlideX
                lastSlideX = e.x
                lastSlideTime = e.eventTime
                val pitch = (getChildAt(0).width + gap).coerceAtLeast(1).toFloat()
                val tilesPerSec = (dx / dt) * 1000f / pitch
                smoothedSpeed = smoothedSpeed * SPEED_KEEP + tilesPerSec * (1f - SPEED_KEEP)
                slideStretch.animateTo(stretchForVelocity(smoothedSpeed), spec())
                at.snapTo(v)
                val near = v.roundToInt()
                if (near != lastTick) {
                    lastTick = near
                    val fast = (abs(smoothedSpeed) / FAST_SLIDE_TILES_PER_SEC).coerceIn(0f, 1f)
                    feel(Haptic.Step, 1f - fast * FAST_STEP_LIGHTEN)
                }
            }
            MotionEvent.ACTION_UP -> {
                sliding = false
                smoothedSpeed = 0f
                slideStretch.animateTo(0f, spec())
                val chosen = v.roundToInt().coerceIn(0, maxOf(0, count - 1))
                at.animateTo(chosen.toFloat(), spec())
                if (chosen < count) tiles[chosen].reactChosen()
                onWay?.invoke(chosen)
            }
            MotionEvent.ACTION_CANCEL -> {
                sliding = false
                smoothedSpeed = 0f
                slideStretch.animateTo(0f, spec())
                at.animateTo(at.value.roundToInt().toFloat(), spec())
            }
        }
        return true
    }

    /** The fractional tile index under ([x], [y]): the row the finger is on, and along it the highlight's centre follows the finger. */
    private fun indexAt(x: Float, y: Float): Float {
        val tile = getChildAt(0)
        val row = (y / (tile.height + gap)).toInt().coerceIn(0, (count - 1) / columns)
        val first = row * columns
        val inRow = minOf(columns, count - first)
        val pitch = (tile.width + gap).toFloat()
        val along = if (inRow == 1) 0f else ((x - tile.width / 2f) / pitch).coerceIn(0f, (inRow - 1).toFloat())
        return first + along
    }

    /** One way: its glyph over its name, drawn directly so re-inking it every frame allocates nothing. */
    private inner class Tile(private val index: Int) : View(context) {
        var label = ""
            private set
        private var shown: CharSequence = ""
        private val glyphs = HashMap<Icons.Icon, IconDrawable>()
        private var icon: IconDrawable? = null
        private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val press = PressDrawable(settings)
        private val give = Spring(GIVE_PRECISION) { s ->
            scaleX = s
            scaleY = s
        }.also { it.snapTo(1f) }
        private var glyphSize = 0
        private var padY = 0
        private var labelGap = 0

        init {
            background = press
            isClickable = true
            setOnClickListener {
                at.animateTo(index.toFloat(), spec())
                reactChosen()
                onWay?.invoke(index)
            }
        }

        override fun setPressed(pressed: Boolean) {
            super.setPressed(pressed)
            give.animateTo(if (pressed) TILE_PRESS_SCALE else 1f, spec())
        }

        override fun jumpDrawablesToCurrentState() {
            super.jumpDrawablesToCurrentState()
            give.snapTo(if (isPressed) TILE_PRESS_SCALE else 1f)
        }

        /** Quick tactile pop right before the chosen way launches. */
        fun reactChosen() = give.animateTo(1f, spec(), startVelocity = TILE_CHOOSE_VELOCITY)

        fun resetPress() {
            isPressed = false
            press.jumpToCurrentState()
            give.snapTo(1f)
        }

        fun bind(label: String, glyph: Icons.Icon) {
            this.label = label
            contentDescription = label
            icon = glyphs.getOrPut(glyph) { IconDrawable(glyph) }.also { it.style(text.color) }
            fitLabel()
            invalidate()
        }

        fun applyTheme(theme: Theme) {
            text.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, theme.sp(Globals.Type.DETAIL), resources.displayMetrics)
            text.typeface = theme.strong
            press.color = theme.pressed
            press.radius = theme.radiusInner
            glyphSize = theme.dp(Globals.Space.WAY_GLYPH).toInt()
            padY = theme.dp(Globals.Space.WAY_PAD_Y).toInt()
            labelGap = theme.dp(Globals.Space.WAY_LABEL_GAP).toInt()
            fitLabel()
        }

        fun ink(color: Int) {
            if (text.color == color) return
            text.color = color
            icon?.style(color)
            invalidate()
        }

        private fun fitLabel() {
            val room = (width - 2 * padY).toFloat()
            shown = if (room > 0) TextUtils.ellipsize(label, text, room, TextUtils.TruncateAt.END) else label
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = fitLabel()

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val fm = text.fontMetricsInt
            val h = padY * 2 + glyphSize + labelGap + (fm.descent - fm.ascent)
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h)
        }

        override fun onDraw(canvas: Canvas) {
            val left = (width - glyphSize) / 2
            icon?.let {
                it.setBounds(left, padY, left + glyphSize, padY + glyphSize)
                it.draw(canvas)
            }
            val baseline = padY + glyphSize + labelGap - text.fontMetricsInt.ascent
            canvas.drawText(shown, 0, shown.length, width / 2f, baseline.toFloat(), text)
        }
    }

    companion object {
        private const val PRECISION = 0.001f
        private const val GIVE_PRECISION = 0.0005f
        private const val SPEED_KEEP = 0.55f

        /** Highlight stretch geometry during travel between tiles. */
        private const val MAX_STRETCH_SHARE = 0.24f
        private const val LEAD_SHARE = 0.65f
        private const val WAIST_PINCH_SHARE = 0.04f
        private const val STRETCH_HALF_SPEED = 5f
        private const val STRETCH_EPSILON = 0.004f

        /** Chosen tile press give and pre-launch pop velocity. */
        private const val TILE_PRESS_SCALE = 0.95f
        private const val TILE_CHOOSE_VELOCITY = 1.6f

        /** Faster tile slides lighten [Haptic.Step] slightly so rapid ticks stay crisp. */
        private const val FAST_SLIDE_TILES_PER_SEC = 10f
        private const val FAST_STEP_LIGHTEN = 0.35f

        /** Bounded signed highlight stretch in (-1, 1) for a tile-travel velocity (tiles/sec). */
        internal fun stretchForVelocity(tilesPerSec: Float): Float {
            if (tilesPerSec == 0f) return 0f
            return tilesPerSec / (abs(tilesPerSec) + STRETCH_HALF_SPEED)
        }
    }
}
