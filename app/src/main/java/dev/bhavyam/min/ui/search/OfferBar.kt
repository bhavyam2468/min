package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.columnGravity

/**
 * A few icons resting on the search bar: once something is typed, the places to send it (the web,
 * YouTube, Maps…, each by its glyph).
 * Icons stagger in cleanly on the first character and leave together as one group when cleared.
 * When nothing on the phone matched, the place Enter will search is lit: a soft plate glides behind
 * it, its glyph in full ink, and Enter passes a brief pulse of light onto it.
 */
@SuppressLint("ViewConstructor")
class OfferBar(
    context: Context,
    private val settings: SettingsStore,
    private val onOffer: (SearchItem, View) -> Unit,
) : LinearLayout(context) {

    private val buttons = ArrayList<GlyphView>()
    private val shownIds = ArrayList<String>()
    private var shown = false
    private var entering = true
    private var reverseStagger = false

    private var rise = 0f
    private var leaveDrop = 0f

    /** Single spring driving staggered entry on appear and cohesive exit together on clear. */
    private val reveal = Spring(PRECISION) { applyReveal() }.also {
        it.onRest = {
            if (!shown) {
                visibility = GONE
                resetChildren()
            }
        }
    }

    private var theme: Theme? = null
    private var lit = -1
    private var drawLit = -1
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var plateInset = 0f
    private var plateRadius = 0f
    private var plateExpand = 0f

    /** Soft plate opacity behind the lit offer (0 off … 1 lit). */
    private val glow = Spring(PRECISION) { invalidate() }.also {
        it.onRest = { if (lit < 0) drawLit = -1 }
    }

    /** Horizontal position of the lit plate, gliding smoothly when switching offers. */
    private val plateX = Spring(PLATE_PRECISION) { invalidate() }

    /** Brief pulse of light passed onto the lit offer when Enter runs it. */
    private val enterFlash = Spring(PRECISION) { invalidate() }

    init {
        orientation = HORIZONTAL
        visibility = GONE
        setWillNotDraw(false)
    }

    /** Lights the offer at [index] (−1: none), the one Enter will search. */
    fun light(index: Int) {
        val next = if (index in 0 until childCount) index else -1
        if (next == lit) return
        val hadLit = lit >= 0 && glow.value > GLOW_THRESHOLD
        lit = next
        theme?.let(::inkButtons)
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        if (next < 0) {
            glow.animateTo(0f, spec)
        } else {
            drawLit = next
            val child = getChildAt(next)
            val targetX = child?.left?.toFloat() ?: 0f
            if (hadLit && child != null && child.width > 0) {
                plateX.animateTo(targetX, spec)
            } else {
                plateX.snapTo(targetX)
                glow.snapTo(0f)
                glow.animateTo(1f, spec)
            }
            if (child is GlyphView) child.pop(LIT_POP)
        }
    }

    /** Passes a brief pulse of light onto the lit offer when Enter activates it. */
    fun pulseLit() {
        val index = lit
        if (index !in 0 until childCount) return
        val child = getChildAt(index)
        if (child is GlyphView) child.pop(ENTER_POP)
        enterFlash.snapTo(1f)
        enterFlash.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    /** Snaps hidden immediately with no animation (used when search resets). */
    fun hideNow() {
        shown = false
        lit = -1
        drawLit = -1
        glow.snapTo(0f)
        enterFlash.snapTo(0f)
        reveal.snapTo(0f)
        visibility = GONE
        resetChildren()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val target = getChildAt(drawLit)
        if (target != null && !plateX.isRunning) {
            plateX.snapTo(target.left.toFloat())
        }
    }

    override fun onDraw(canvas: Canvas) {
        val b = getChildAt(drawLit) ?: return
        val a = glow.value.coerceIn(0f, 1f)
        val flash = enterFlash.value.coerceIn(0f, 1f)
        if (a <= 0f && flash <= 0f) return
        val t = theme ?: return
        val left = if (plateX.isRunning) plateX.value else b.left.toFloat()
        val width = b.width.toFloat()
        val childTop = b.top.toFloat() + b.translationY
        val childBottom = b.bottom.toFloat() + b.translationY
        val grow = flash * plateExpand
        box.set(left - grow, childTop - grow, left + width + grow, childBottom + grow)
        box.inset(plateInset, plateInset)
        val r = minOf(plateRadius, box.height() * 0.5f)
        if (a > 0f) {
            plate.alpha = (Color.alpha(t.glassBar) * a * b.alpha).toInt()
            canvas.drawRoundRect(box, r, r, plate)
        }
        if (flash > 0f) {
            flashPaint.alpha = (FLASH_ALPHA * flash * b.alpha * OPAQUE).toInt()
            canvas.drawRoundRect(box, r, r, flashPaint)
        }
    }

    private fun inkButtons(theme: Theme) {
        for (i in buttons.indices) buttons[i].applyTheme(theme, if (i == lit) theme.text else theme.muted)
    }

    /** Offer [offers] for the typed query; with nothing [typed] there is nothing to send. */
    fun show(offers: List<SearchItem>, typed: Boolean) {
        val count = if (typed) offers.size else 0
        val wasShown = shown

        if (count == 0) {
            if (shown) {
                shown = false
                entering = false
                shownIds.clear()
                lit = -1
                glow.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                reveal.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
            } else if (visibility == VISIBLE && !reveal.isRunning) {
                visibility = GONE
                resetChildren()
            }
            return
        }

        val same = count == shownIds.size && (0 until count).all { shownIds[it] == offers[it].id }
        if (!same) {
            shownIds.clear()
            while (buttons.size < count) buttons += newButton()
            removeAllViews()
            lit = -1
            drawLit = -1
            glow.snapTo(0f)
            for (i in 0 until count) {
                val button = buttons[i]
                val offer = offers[i]
                shownIds += offer.id
                button.tag = offer
                button.contentDescription = offer.title
                button.show(offer.actions.firstOrNull()?.glyph ?: Icons.globe, animate = false)
                addView(button)
            }
        } else {
            // Update tags in place so the latest Offer instances are always bound without relayout.
            for (i in 0 until count) buttons[i].tag = offers[i]
        }

        val firstAppear = !wasShown || visibility != VISIBLE
        shown = true
        entering = true
        if (firstAppear) {
            visibility = VISIBLE
            reveal.snapTo(0f)
            reveal.animateTo(1f, settings.spring(SettingsRegistry.RESULTS_MOTION))
        } else if (reveal.target < 1f) {
            reveal.animateTo(1f, settings.spring(SettingsRegistry.RESULTS_MOTION))
        }
    }

    private fun applyReveal() {
        val p = reveal.value
        val count = childCount
        if (entering) {
            for (i in 0 until count) {
                val child = getChildAt(i)
                val order = if (reverseStagger) count - 1 - i else i
                val local = TypingDiff.staggerProgress(p, order, count)
                child.alpha = local
                child.translationY = (1f - local) * rise
                val s = SCALE_FROM + (1f - SCALE_FROM) * local
                child.scaleX = s
                child.scaleY = s
            }
        } else {
            // Leaving on clear: all icons exit together as one cohesive bar.
            val c = p.coerceIn(0f, 1f)
            val dy = (1f - c) * leaveDrop
            val s = SCALE_FROM + (1f - SCALE_FROM) * c
            for (i in 0 until count) {
                val child = getChildAt(i)
                child.alpha = c
                child.translationY = dy
                child.scaleX = s
                child.scaleY = s
            }
        }
        if (drawLit >= 0) invalidate()
    }

    private fun resetChildren() {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.alpha = 1f
            child.translationY = 0f
            child.scaleX = 1f
            child.scaleY = 1f
        }
    }

    private fun newButton() = GlyphView(context, settings).apply {
        setOnClickListener { v -> (v.tag as? SearchItem)?.let { onOffer(it, v) } }
        theme?.let { applyTheme(it, it.muted) }
    }

    fun applyTheme(theme: Theme, column: Int) {
        this.theme = theme
        rise = theme.dp(RISE_DP)
        leaveDrop = theme.dp(LEAVE_DROP_DP)
        val g = columnGravity(column)
        gravity = g
        reverseStagger = (g and Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.END
        plate.color = theme.glassBar
        flashPaint.color = if (theme.tokens.chroma > CHROMA_THRESHOLD) theme.primary.ink else theme.text
        plateInset = theme.dp(Globals.Space.BAR_BUTTON_INSET)
        plateRadius = theme.radiusInside(plateInset)
        plateExpand = theme.dp(PLATE_EXPAND_DP)
        inkButtons(theme)
    }

    private companion object {
        const val PRECISION = 0.002f
        const val PLATE_PRECISION = 0.2f
        const val OPAQUE = 255
        const val CHROMA_THRESHOLD = 0.01f
        const val GLOW_THRESHOLD = 0.05f
        const val SCALE_FROM = 0.88f
        const val RISE_DP = 10f
        const val LEAVE_DROP_DP = 6f
        const val PLATE_EXPAND_DP = 2f
        const val FLASH_ALPHA = 0.16f
        const val LIT_POP = 0.55f
        const val ENTER_POP = 1.1f
    }
}
