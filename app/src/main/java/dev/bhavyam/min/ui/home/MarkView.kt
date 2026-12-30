package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.apps.AppEntry
import dev.bhavyam.min.icons.AppIcons
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.ThumbDrawable

/**
 * The icon of something on home, in one colour (or an app's own icon as it is): an app's own shape ([AppIcons]), what a thing does
 * (a switch, a file), or its first letter when there is neither. It never holds a name up: a shape
 * that comes late fades in. A switch that is off is drawn faint.
 */
@SuppressLint("ViewConstructor")
class MarkView(context: Context, private val settings: SettingsStore, private val icons: AppIcons) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val letterPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var item: SearchItem? = null
    private var side = 0
    private var tint = 0
    private var icon: AppIcons.Icon? = null

    /** Apps wear their own icon, rounded like everything else, and that icon to draw. */
    private var own = false
    private var radius = 0f
    private var picture: ThumbDrawable? = null
    private var glyph: IconDrawable? = null
    private var letter = ""

    private val arrive = Spring(PRECISION) { invalidate() }
    private val lit = Spring(PRECISION) { invalidate() }

    init {
        lit.snapTo(1f)
    }

    /** [own]: apps show their own icon, rounded as this theme rounds. */
    fun style(side: Int, tint: Int, typeface: Typeface, own: Theme?) {
        if (this.own != (own != null)) {
            this.own = own != null
            icon = null
            picture = null
        }
        radius = own?.radiusOf(side.toFloat()) ?: 0f
        this.tint = tint
        letterPaint.typeface = typeface
        letterPaint.textSize = side * LETTER_SHARE
        glyph?.style(tint)
        if (this.side != side) {
            this.side = side
            requestLayout()
        }
        load()
        invalidate()
    }

    fun bind(item: SearchItem) {
        if (this.item?.id != item.id) {
            icon = null
            picture = null
            letter = item.title.trim().take(1).uppercase()
            glyph = item.takeIf { it !is AppEntry }?.actions?.firstOrNull()?.glyph?.takeIf { it !== Icons.open }?.let(::IconDrawable)
            glyph?.style(tint)
            arrive.snapTo(if (item is AppEntry) 0f else 1f)
        }
        this.item = item
        load()
    }

    /** Shows whether what it stands for is on. */
    fun light(on: Boolean, animate: Boolean) {
        val to = if (on) 1f else Globals.Alpha.DISABLED
        if (animate) lit.animateTo(to, settings.spring(SettingsRegistry.CONTROL_MOTION)) else lit.snapTo(to)
    }

    private fun load() {
        val app = item as? AppEntry ?: return
        if (side <= 0) return
        val had = icon != null
        val asked = own
        val now = icons.get(app, side, own) { late ->
            if (item?.id != app.id || own != asked) return@get
            val first = icon == null
            take(late)
            if (first) arrive.animateTo(1f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
            invalidate()
        } ?: return
        take(now)
        if (!had) arrive.snapTo(1f)
    }

    private fun take(next: AppIcons.Icon) {
        if (own && icon !== next) picture = next.shape?.let(::ThumbDrawable)
        icon = next
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(side, side)

    override fun onDraw(canvas: Canvas) {
        val a = arrive.value.coerceIn(0f, 1f)
        if (a <= 0f) return
        val alpha = (Color.alpha(tint) * a * lit.value.coerceIn(0f, 1f)).toInt()
        val shape = icon?.shape
        val drawn = glyph
        val whole = picture
        when {
            own && whole != null -> {
                whole.radius = radius
                whole.setBounds(0, 0, side, side)
                whole.alpha = (OPAQUE * a * lit.value.coerceIn(0f, 1f)).toInt()
                whole.draw(canvas)
            }
            shape != null -> {
                paint.color = tint
                paint.alpha = alpha
                // Made for this very size, except for the moment before the right one comes.
                val s = side / shape.width.toFloat()
                val save = canvas.save()
                canvas.scale(s, s)
                canvas.drawBitmap(shape, 0f, 0f, paint)
                canvas.restoreToCount(save)
            }
            drawn != null -> {
                val inset = (side * GLYPH_INSET).toInt()
                drawn.setBounds(inset, inset, side - inset, side - inset)
                drawn.alpha = alpha
                drawn.draw(canvas)
            }
            else -> {
                letterPaint.color = tint
                letterPaint.alpha = alpha
                canvas.drawText(letter, side / 2f, (side - letterPaint.ascent() - letterPaint.descent()) / 2f, letterPaint)
            }
        }
    }

    private companion object {
        const val PRECISION = 0.004f
        const val OPAQUE = 255

        /** A standing-in letter's text size, and a thin glyph's margin, as shares of the icon. */
        const val LETTER_SHARE = 0.86f
        const val GLYPH_INSET = 0.06f
    }
}
