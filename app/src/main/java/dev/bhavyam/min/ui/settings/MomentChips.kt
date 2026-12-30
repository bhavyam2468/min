package dev.bhavyam.min.ui.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import dev.bhavyam.min.Globals
import dev.bhavyam.min.settings.Feel
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import kotlin.math.min

/**
 * The names of the moments under the [FeelPad], wrapping onto more lines as needed. The picked one is
 * filled; a small dot follows the name of a moment that has a feel of its own.
 */
internal class MomentChips(context: Context, private val moments: List<Feel>, private val settings: SettingsStore) {

    private val d = context.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val metrics = Paint.FontMetrics()
    private val boxes = Array(moments.size) { RectF() }

    /** A moment by its name; the one they all follow is simply everything. */
    private val names = moments.map { if (it.follows == null) EVERYTHING else it.title }
    private var radius = 0f
    private var ink = 0
    private var muted = 0

    fun applyTheme(theme: Theme) {
        fill.color = theme.primary.soft
        ink = theme.primary.ink
        muted = theme.muted
        text.typeface = theme.regular
        text.textSize = theme.em(Globals.Type.CHIP)
        radius = theme.radiusInner
    }

    /** Place the chips in [width] from [top] down; returns the height they take. */
    fun layout(width: Float, top: Float): Float {
        var x = 0f
        var y = top
        val height = HEIGHT * d
        for (i in moments.indices) {
            val w = text.measureText(names[i]) + 2 * SIDE * d
            if (x > 0f && x + w > width) {
                x = 0f
                y += height + GAP * d
            }
            boxes[i].set(x, y, x + w, y + height)
            x += w + GAP * d
        }
        return y + height - top
    }

    fun draw(canvas: Canvas, picked: Int) {
        text.getFontMetrics(metrics)
        for (i in moments.indices) {
            val box = boxes[i]
            if (i == picked) {
                val r = min(radius, box.height() / 2f)
                canvas.drawRoundRect(box, r, r, fill)
            }
            text.color = if (i == picked) ink else muted
            canvas.drawText(names[i], box.left + SIDE * d, box.centerY() - (metrics.ascent + metrics.descent) / 2f, text)
            if (moments[i].follows != null && settings.hasOwn(moments[i])) {
                mark.color = text.color
                canvas.drawCircle(box.right - SIDE * d / 2f, box.centerY(), MARK * d, mark)
            }
        }
    }

    /** The chip at [x], [y], or -1. */
    fun at(x: Float, y: Float): Int = boxes.indexOfFirst { it.contains(x, y) }

    private companion object {
        const val EVERYTHING = "Everything"
        const val HEIGHT = 32f
        /** Room either side of a name; the own-feel dot sits in the right one. */
        const val SIDE = 12f
        const val GAP = 4f
        const val MARK = 2.5f
    }
}
