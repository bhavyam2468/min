package dev.bhavyam.min.ui.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.ThumbDrawable

/**
 * What stands before a result's name, always the same size so names line up: its picture (an app's
 * icon, a face, a photo, a document's first page), the colour it is, or else what it does, as a glyph
 * on a soft tile; a person without a picture is their initial.
 */
class Emblem(context: Context, private val thumbs: Thumbs) : View(context) {

    private val tile = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letter = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var side = 0
    private var radius = 0f
    private var ink = 0
    private var plain = 0

    private var item: SearchItem? = null
    private var picture: ThumbDrawable? = null
    private var pictured: Bitmap? = null
    private var glyph: IconDrawable? = null
    private var initial = ""

    fun show(item: SearchItem) {
        this.item = item
        tile.color = item.swatch ?: plain
        initial = if (item.isPerson) item.title.trim().take(1).uppercase() else ""
        glyph = if (item.swatch != null || item.isPerson) null else glyphOf(item)?.let { IconDrawable(it).apply { style(ink) } }
        load(item)
        invalidate()
    }

    /** What it does; something to read (a meaning, a summary) is a book, whatever opening it opens. */
    private fun glyphOf(item: SearchItem) = if (item.summary != null) Icons.book else item.actions.firstOrNull()?.glyph

    private fun load(item: SearchItem) {
        val made = if (side == 0) null else thumbs.get(item, side) {
            if (this.item === item) {
                load(item)
                invalidate()
            }
        }
        if (made === pictured) return
        pictured = made
        picture = made?.let { ThumbDrawable(it).apply { radius = this@Emblem.radius } }
    }

    fun applyTheme(theme: Theme, side: Int) {
        radius = theme.radiusOf(side.toFloat())
        ink = theme.primary.ink
        plain = Theme.withAlpha(theme.text, Globals.Alpha.TILE)
        letter.color = ink
        letter.typeface = theme.strong
        letter.textSize = side * LETTER_SHARE
        picture?.radius = radius
        if (this.side != side) {
            this.side = side
            pictured = null
            picture = null
            requestLayout()
        }
        item?.let(::show)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(side, side)

    override fun onDraw(canvas: Canvas) {
        val s = side.toFloat()
        picture?.let {
            it.setBounds(0, 0, side, side)
            it.draw(canvas)
            return
        }
        canvas.drawRoundRect(0f, 0f, s, s, radius, radius, tile)
        if (initial.isNotEmpty()) canvas.drawText(initial, s / 2f, (s - letter.ascent() - letter.descent()) / 2f, letter)
        glyph?.let {
            val inset = (side * GLYPH_INSET).toInt()
            it.setBounds(inset, inset, side - inset, side - inset)
            it.draw(canvas)
        }
    }

    private companion object {
        /** Shares of its side: an initial's text size, and the margin around a glyph. */
        const val LETTER_SHARE = 0.5f
        const val GLYPH_INSET = 0.24f
    }
}
