package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.Checklist
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.style
import kotlin.math.hypot

/**
 * A result's checklist (the tasks), under its name: a line per entry, a box before each. Touch a
 * line to tick it: the box fills out from where the finger landed, its checkmark draws itself along
 * its two strokes, and the strikethrough sweeps left-to-right as the words go quiet; touch again
 * and the whole motion runs in reverse. Lines are pooled, so showing it again allocates nothing new.
 */
@SuppressLint("ViewConstructor")
class ChecklistView(context: Context, private val settings: SettingsStore) : LinearLayout(context) {

    private var list: Checklist? = null
    private var theme: Theme? = null
    private val lines = ArrayList<Line>()

    init {
        orientation = VERTICAL
        visibility = GONE
    }

    fun bind(list: Checklist?) {
        val sameList = this.list === list
        this.list = list
        visibility = if (list == null) GONE else VISIBLE
        if (list == null) return
        while (lines.size < list.size) lines += Line(lines.size).also { line -> theme?.let(line::applyTheme); addView(line) }
        for (i in lines.indices) {
            val line = lines[i]
            val visible = i < list.size
            line.visibility = if (visible) VISIBLE else GONE
            if (!sameList) line.resetState()
            if (visible) line.show(list.text(i), list.isDone(i))
        }
    }

    /** Clears transient press highlights when a host row is recycled. */
    fun resetPress() {
        for (i in lines.indices) lines[i].resetPress()
    }

    fun applyTheme(theme: Theme) {
        this.theme = theme
        lines.forEach { it.applyTheme(theme) }
    }

    /** One entry: its box and its words. */
    private inner class Line(private val index: Int) : TextView(context) {
        private val box = BoxDrawable()
        private val press = PressDrawable(settings)
        private val strikePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        private var inkColor = 0
        private var mutedColor = 0
        private var shownColor = 0
        private var strikeProgress = 0f
        private var done = false

        /** Whether it has shown an entry yet: the first is shown as it is, later changes spring. */
        private var shown = false

        private val tick = Spring(PRECISION) { p ->
            box.progress = p
            box.invalidateSelf()
            strikeProgress = strikePhase(p)
            val clamped = p.coerceIn(0f, 1f)
            if (inkColor != 0 || mutedColor != 0) {
                val c = Theme.mix(inkColor, mutedColor, clamped)
                if (c != shownColor) {
                    shownColor = c
                    setTextColor(c)
                }
            }
            invalidate()
        }

        init {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            background = press
            isClickable = true
            setOnClickListener {
                feel(Haptic.Do)
                show(text.toString(), !done)
                list?.toggle(index)
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP) {
                setBoxOriginFromTouch(event.x, event.y)
            }
            return super.onTouchEvent(event)
        }

        /** Maps a touch on the line into normalized [0..1] coordinates inside the leading checkbox. */
        private fun setBoxOriginFromTouch(x: Float, y: Float) {
            val bw = box.bounds.width().toFloat()
            val bh = box.bounds.height().toFloat()
            if (bw <= 0f || bh <= 0f) {
                box.originX = 0.5f
                box.originY = 0.5f
                return
            }
            val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
            val boxLeft = if (rtl) width - paddingEnd - bw else paddingStart.toFloat()
            val boxTop = (height - bh) / 2f
            box.originX = ((x - boxLeft) / bw).coerceIn(0f, 1f)
            box.originY = ((y - boxTop) / bh).coerceIn(0f, 1f)
        }

        fun resetState() {
            shown = false
            box.originX = 0.5f
            box.originY = 0.5f
            resetPress()
        }

        fun resetPress() {
            isPressed = false
            press.jumpToCurrentState()
        }

        fun show(words: String, isDone: Boolean) {
            if (!TextUtils.equals(text, words)) text = words
            if (shown && isDone == done) return
            val animate = shown
            shown = true
            done = isDone
            val to = if (isDone) 1f else 0f
            if (animate) tick.animateTo(to, settings.spring(SettingsRegistry.CONTROL_MOTION)) else tick.snapTo(to)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val s = strikeProgress
            if (s <= 0f) return
            val l = layout ?: return
            if (l.lineCount == 0) return
            val textLeft = compoundPaddingLeft + l.getLineLeft(0)
            val textRight = compoundPaddingLeft + l.getLineRight(0)
            val span = textRight - textLeft
            if (span <= 0f) return
            val y = baseline + paint.fontMetrics.ascent * STRIKE_Y_SHARE
            strikePaint.color = Theme.mix(inkColor, mutedColor, s)
            if (layoutDirection == LAYOUT_DIRECTION_RTL) {
                canvas.drawLine(textRight, y, textRight - span * s, y, strikePaint)
            } else {
                canvas.drawLine(textLeft, y, textLeft + span * s, y, strikePaint)
            }
        }

        fun applyTheme(theme: Theme) {
            inkColor = theme.text
            mutedColor = theme.muted
            val current = Theme.mix(inkColor, mutedColor, box.progress.coerceIn(0f, 1f))
            shownColor = current
            style(theme, Globals.Type.RESULT, current)
            strikePaint.strokeWidth = theme.dp(STRIKE_STROKE_DP)
            val size = textSize.toInt()
            box.setBounds(0, 0, size, size)
            box.edge = theme.muted
            box.fill = theme.primary.color
            box.ink = theme.primary.on
            box.stroke = theme.dp(BOX_STROKE_DP)
            box.radius = theme.radiusOf(size.toFloat())
            setCompoundDrawablesRelative(box, null, null, null)
            compoundDrawablePadding = theme.dp(Globals.Space.SWATCH_GAP).toInt()
            val gap = (theme.em(Globals.Space.RESULT_GAP) * theme.density).toInt()
            setPadding(0, gap, 0, gap)
            press.color = theme.pressed
            press.radius = theme.radiusInner
        }
    }

    /**
     * The box before an entry: an outline that fills radially out from where the finger touched
     * ([originX], [originY]) and draws its checkmark progressively along both strokes.
     */
    private class BoxDrawable : Drawable() {
        var progress = 0f
        var edge = 0
        var fill = 0
        var ink = 0
        var stroke = 1f
            set(value) { field = value; clipDirty = true }
        var radius = 0f
            set(value) { field = value; clipDirty = true }
        var originX = 0.5f
        var originY = 0.5f

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val rect = RectF()
        private val clipPath = Path()
        private val check = Path()
        private var clipDirty = true

        override fun onBoundsChange(bounds: Rect) {
            clipDirty = true
        }

        private fun ensureClip() {
            if (!clipDirty) return
            clipDirty = false
            val b = bounds
            rect.set(b.left + stroke / 2f, b.top + stroke / 2f, b.right - stroke / 2f, b.bottom - stroke / 2f)
            clipPath.rewind()
            if (!rect.isEmpty) clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            ensureClip()
            val fillP = fillPhase(progress)
            val outlineAlpha = ((1f - fillP) * OPAQUE).toInt()
            if (outlineAlpha > 0) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = stroke
                paint.color = edge
                paint.alpha = outlineAlpha
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
            if (fillP > 0f) {
                val ox = rect.left + rect.width() * originX
                val oy = rect.top + rect.height() * originY
                val maxR = hypot(maxOf(ox - rect.left, rect.right - ox), maxOf(oy - rect.top, rect.bottom - oy))
                paint.style = Paint.Style.FILL
                paint.color = fill
                paint.alpha = OPAQUE
                val save = canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawCircle(ox, oy, maxR * fillP, paint)
                canvas.restoreToCount(save)
            }

            val checkP = checkPhase(progress)
            if (checkP <= 0f) return
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            val x0 = b.left + w * CHECK_X0
            val y0 = b.top + h * CHECK_Y0
            val x1 = b.left + w * CHECK_X1
            val y1 = b.top + h * CHECK_Y1
            val x2 = b.left + w * CHECK_X2
            val y2 = b.top + h * CHECK_Y2
            check.rewind()
            check.moveTo(x0, y0)
            if (checkP <= CHECK_LEG1_SHARE) {
                val f = checkP / CHECK_LEG1_SHARE
                check.lineTo(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f)
            } else {
                check.lineTo(x1, y1)
                val f = ((checkP - CHECK_LEG1_SHARE) / (1f - CHECK_LEG1_SHARE)).coerceIn(0f, 1f)
                check.lineTo(x1 + (x2 - x1) * f, y1 + (y2 - y1) * f)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = stroke * TICK_WEIGHT
            paint.color = ink
            paint.alpha = OPAQUE
            canvas.drawPath(check, paint)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val PRECISION = 0.001f
        private const val OPAQUE = 255

        /** The box's outline (dp), its tick multiplier, and the sweeping strikethrough thickness (dp). */
        private const val BOX_STROKE_DP = 1.5f
        private const val TICK_WEIGHT = 1.4f
        private const val STRIKE_STROKE_DP = 1.4f

        /** Vertical height of the strikethrough above baseline, as a share of font ascent. */
        private const val STRIKE_Y_SHARE = 0.34f

        /** Normalized checkmark vertices inside the box, and the short first leg's share of total length. */
        private const val CHECK_X0 = 0.24f
        private const val CHECK_Y0 = 0.52f
        private const val CHECK_X1 = 0.43f
        private const val CHECK_Y1 = 0.71f
        private const val CHECK_X2 = 0.77f
        private const val CHECK_Y2 = 0.31f
        private const val CHECK_LEG1_SHARE = 0.34f

        /** Choreography windows across the single [0..1] tick spring so fill leads, check draws, strike sweeps. */
        private const val FILL_END = 0.60f
        private const val CHECK_START = 0.24f
        private const val STRIKE_START = 0.14f

        /** Radial box fill fraction (0 … 1) for spring value [progress]. */
        internal fun fillPhase(progress: Float): Float = (progress / FILL_END).coerceIn(0f, 1f)

        /** Progressive checkmark stroke fraction (0 … 1) for spring value [progress]. */
        internal fun checkPhase(progress: Float): Float = ((progress - CHECK_START) / (1f - CHECK_START)).coerceIn(0f, 1f)

        /** Left-to-right strikethrough sweep fraction (0 … 1) for spring value [progress]. */
        internal fun strikePhase(progress: Float): Float = ((progress - STRIKE_START) / (1f - STRIKE_START)).coerceIn(0f, 1f)
    }
}
