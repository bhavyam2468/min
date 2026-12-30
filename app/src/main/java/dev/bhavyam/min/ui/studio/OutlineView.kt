package dev.bhavyam.min.ui.studio

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.clock.Field
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.home.Block
import dev.bhavyam.min.ui.home.HomeView

/**
 * What the editor draws over home: a dashed outline round each block, and where the finger is —
 * a solid ring on a touched block, a bar on a touched side, a dot on a touched corner (Token
 * Studio's highlights). While a block is lifted (or the grid is being set) the grid's [dots] show,
 * and a lifted block's centre is marked, since that is what snaps onto them.
 */
class OutlineView(context: Context, private val home: HomeView, settings: SettingsStore) : View(context) {

    private val d = resources.displayMetrics.density
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d
        pathEffect = DashPathEffect(floatArrayOf(Globals.Space.OUTLINE_DASH * d, Globals.Space.OUTLINE_DASH * d), 0f)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RING * d
    }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var radius = 0f

    private val ghostPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val trayPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val trayMetrics = Paint.FontMetrics()
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    /** Inside the clock: which block is open, its pieces (in this view's coordinates) and the touched one. */
    private var inside: Block? = null
    private var pieces: Array<RectF> = emptyArray()
    private var pieceCount = 0
    private var activePiece = -1
    private var caret: RectF? = null
    private var tray: List<TrayItem> = emptyList()
    private var ghost: String? = null
    private var ghostX = 0f
    private var ghostY = 0f

    /** A field not on the clock yet, offered beside it; [rect] is where it is drawn and touched. */
    class TrayItem(val field: Field, val text: String) {
        val rect = RectF()
    }

    private var hit: Hit? = null

    /** Home's grid points, while they matter. */
    val dots = GridDots(settings, d, ::invalidate)

    /** Whether the blocks' outlines step aside (the grid is being set, not a block). */
    var bare = false
        set(value) {
            field = value
            invalidate()
        }
    private val name = RectF()
    private val held = RectF()

    fun applyTheme(theme: Theme) {
        dashed.color = Theme.withAlpha(theme.text, Globals.Alpha.OUTLINE)
        ring.color = theme.text
        mark.color = theme.text
        dots.applyTheme(theme)
        radius = theme.radiusSurface
        caretPaint.color = theme.text
        caretPaint.strokeWidth = CARET * d
        ghostPaint.color = theme.text
        ghostPaint.typeface = theme.regular
        ghostPaint.textSize = theme.em(1f)
        trayPaint.color = theme.muted
        trayPaint.typeface = theme.regular
        trayPaint.textSize = theme.em(1f)
        invalidate()
    }

    /** The paint the tray is drawn with, so the editor can measure items the same way. */
    val trayText: TextPaint get() = trayPaint

    /** Editing inside [block] (null: not inside anything), with its parts at [rects]. */
    fun setInside(block: Block?, rects: Array<RectF>, count: Int, active: Int) {
        inside = block
        pieces = rects
        pieceCount = count
        activePiece = active
        invalidate()
    }

    fun setCaret(r: RectF?) {
        caret = r
        invalidate()
    }

    fun setTray(items: List<TrayItem>) {
        tray = items
        invalidate()
    }

    /** Text carried under the finger (a piece being moved or added), or null. */
    fun setGhost(text: String?, x: Float, y: Float) {
        ghost = text
        ghostX = x
        ghostY = y
        invalidate()
    }

    fun highlight(hit: Hit?) {
        this.hit = hit
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val pad = Globals.Space.OUTLINE_PAD * d
        val r = radius
        val h = hit
        val carried = h?.block?.takeIf { h.zone == Zone.Move }
        if (carried != null) {
            home.bounds(carried, held)
            held.inset(-pad, -pad)
        }
        dots.draw(canvas, held.takeIf { carried != null })
        for (block in home.blocks) {
            if (bare) break
            home.bounds(block, rect)
            if (rect.isEmpty) continue
            // Round the name too, or the place where an unnamed group's would go.
            if (block.isGroup && home.nameBounds(block.group, name)) rect.union(name)
            rect.inset(-pad, -pad)
            val touched = h != null && h.block == block && h.line < 0
            val open = inside == block
            canvas.drawRoundRect(rect, r, r, if (open || touched && h.part == Part.Body) ring else dashed)
            if (touched && h.part != Part.Body) drawPart(canvas, h.part)
            if (touched && h.zone == Zone.Move && !dots.isHolding) {
                home.bounds(block, rect)
                canvas.drawCircle(rect.centerX(), rect.centerY(), CENTRE_DOT * d / 2, mark)
            }
        }
        if (inside != null) drawInside(canvas)
    }

    /** A bar along the touched side, or a dot on the touched corner, of [rect]. */
    private fun drawPart(canvas: Canvas, part: Part) {
        val x = when (part.sx) { -1 -> rect.left; 1 -> rect.right; else -> rect.centerX() }
        val y = when (part.sy) { -1 -> rect.top; 1 -> rect.bottom; else -> rect.centerY() }
        if (part.isCorner) {
            canvas.drawCircle(x, y, CORNER_DOT * d / 2, mark)
            return
        }
        val half = BAR * d / 2
        if (part.sx != 0) {
            val len = rect.height() * SIDE_BAR / 2
            canvas.drawRoundRect(x - half, y - len, x + half, y + len, half, half, mark)
        } else {
            val len = rect.width() * END_BAR / 2
            canvas.drawRoundRect(x - len, y - half, x + len, y + half, half, half, mark)
        }
    }

    private fun drawInside(canvas: Canvas) {
        val pad = PIECE_PAD * d
        for (i in 0 until pieceCount) {
            rect.set(pieces[i])
            rect.inset(-pad, -pad)
            val r = minOf(radius, rect.height() / 2f)
            canvas.drawRoundRect(rect, r, r, if (i == activePiece) ring else dashed)
        }
        caret?.let {
            if (it.width() < 1f) canvas.drawLine(it.left, it.top, it.left, it.bottom, caretPaint)
            else canvas.drawLine(it.left, it.top, it.right, it.top, caretPaint)
        }
        val fm = trayMetrics
        trayPaint.getFontMetrics(fm)
        for (item in tray) {
            val r = minOf(radius, item.rect.height() / 2f)
            canvas.drawRoundRect(item.rect, r, r, dashed)
            val baseline = item.rect.centerY() - (fm.ascent + fm.descent) / 2
            canvas.drawText(item.text, item.rect.left + pad * 2, baseline, trayPaint)
        }
        ghost?.let {
            val w = ghostPaint.measureText(it)
            canvas.drawText(it, ghostX - w / 2, ghostY - GHOST_LIFT * d, ghostPaint)
        }
    }

    private companion object {
        const val RING = 1.5f
        const val BAR = 3f
        const val CORNER_DOT = 10f
        const val SIDE_BAR = 0.52f
        const val END_BAR = 0.4f

        /** The mark at a lifted block's centre. */
        const val CENTRE_DOT = 6f
        const val CARET = 2f
        const val PIECE_PAD = 3f
        /** The carried piece floats this far above the finger, so it can be seen. */
        const val GHOST_LIFT = 40f
    }
}
