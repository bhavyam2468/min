package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.Copied
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.PressDrawable

/**
 * Something was copied a moment ago and nothing is typed yet: a small glass pill grows out of the
 * bar's top edge saying what it is ("Paste link"). A tap puts it in the bar; pasted, or typed past,
 * the same thing isn't offered again.
 */
@SuppressLint("ViewConstructor")
class PasteChip(context: Context, private val settings: SettingsStore, private val onPaste: (CharSequence) -> Unit) : View(context) {

    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val icon = IconDrawable(Icons.paste)
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val press = PressDrawable(settings)
    private var radius = 0f
    private var pad = 0f
    private var gap = 0f
    private var iconSize = 0f
    private var tall = 0f

    private var said = ""

    /** When what is offered was copied, and the last that was offered and is done with. */
    private var offered = 0L
    private var done = 0L
    private var wanted = false

    private val out = Spring(PRECISION) { p ->
        alpha = p.coerceIn(0f, 1f)
        scaleX = SMALL + (1f - SMALL) * p
        scaleY = scaleX
        translationY = (1f - p) * height
        if (p <= 0f && !wanted) visibility = GONE
    }

    init {
        visibility = GONE
        background = press
        setOnClickListener { paste() }
    }

    /** Offers what was just copied, when [free]: nothing is typed yet. */
    fun show(free: Boolean) {
        val copied = if (settings[SettingsRegistry.OFFER_PASTE]) Copied.recent(clipboard)?.takeIf { it.at != done } else null
        if (!free && wanted) done = offered
        val show = free && copied != null
        if (show && copied != null) {
            offered = copied.at
            if (said != copied.kind.words) {
                said = copied.kind.words
                contentDescription = said
                requestLayout()
            }
        }
        if (show == wanted) return
        wanted = show
        if (show) {
            visibility = VISIBLE
            out.snapTo(0f)
        }
        out.animateTo(if (show) 1f else 0f, settings.spring(SettingsRegistry.RESULTS_MOTION))
    }

    /** Gone at once (search was reset). */
    fun hideNow() {
        wanted = false
        out.snapTo(0f)
    }

    /** Only now is the clipboard read. */
    private fun paste() {
        val text = try {
            clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
        } catch (_: RuntimeException) {
            null
        }
        done = offered
        if (text.isNullOrBlank()) return show(free = false)
        feel(Haptic.Do)
        onPaste(text.trim())
    }

    fun applyTheme(theme: Theme) {
        words.typeface = theme.strong
        words.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, theme.sp(Globals.Type.CHIP), resources.displayMetrics)
        words.color = theme.text
        icon.style(theme.primary.ink)
        fill.color = theme.glassBar
        press.color = theme.pressed
        radius = theme.radiusSurface
        press.radius = radius
        pad = theme.dp(PAD_DP)
        gap = theme.dp(GAP_DP)
        iconSize = theme.dp(ICON_DP)
        tall = theme.dp(TALL_DP)
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension((pad * 2 + iconSize + gap + words.measureText(said)).toInt(), tall.toInt())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // It grows out of the bar beneath its start.
        pivotX = pad
        pivotY = h.toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = minOf(radius, height / 2f)
        canvas.drawRoundRect(box, r, r, fill)
        val top = (height - iconSize) / 2f
        icon.setBounds(pad.toInt(), top.toInt(), (pad + iconSize).toInt(), (top + iconSize).toInt())
        icon.draw(canvas)
        canvas.drawText(said, pad + iconSize + gap, (height - words.ascent() - words.descent()) / 2f, words)
    }

    private companion object {
        const val PRECISION = 0.002f
        const val SMALL = 0.7f

        /** Its own measures (dp): height, the room at its ends, its glyph and the space after it. */
        const val TALL_DP = 38f
        const val PAD_DP = 14f
        const val ICON_DP = 17f
        const val GAP_DP = 8f
    }
}
