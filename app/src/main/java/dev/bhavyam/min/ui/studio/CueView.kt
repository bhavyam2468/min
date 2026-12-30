package dev.bhavyam.min.ui.studio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.clock.ClockSpec
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Oklch
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.Tokens
import dev.bhavyam.min.theme.WallEffect
import dev.bhavyam.min.ui.common.Themed
import kotlin.math.roundToInt

/**
 * The live preview that floats just above the finger while a drag edits home, drawn as the thing
 * being changed rather than as words: a dot of the colour being chosen (for home's own, with its hue,
 * saturation or lightness), the very corner being
 * rounded (turned to face the corner held), or the gap being opened; on a wallpaper, the effect's
 * name, where it is among the others and how strong it is. It follows the finger, changes with every
 * frame of the edit, and springs in and out. Zones it can't show more clearly than home itself
 * already does (moving, the clock's pieces) get no cue.
 */
class CueView(context: Context, private val settings: SettingsStore) : View(context), Themed {

    private enum class Kind { None, Colour, Ground, Corner, Space, Wall, MusicTint, Note }

    private val d = resources.displayMetrics.density
    private var kind = Kind.None
    private var zone: Zone? = null
    private var part = Part.Body
    private var across = false
    private var fx = 0f
    private var fy = 0f
    private var theme: Theme? = null
    private var gliding = false

    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val corner = Path()
    private var radius = 0f
    private val box = RectF()

    /** What a cue in words says: an icon grid's columns and lines, or how far apart they stand. */
    var note = ""

    private val presence = Spring(PRECISION) { invalidate() }

    init {
        presence.snapTo(0f)
    }

    /** A drag on [zone] (at [part]) is under way with the finger at ([x], [y]). */
    fun follow(zone: Zone, part: Part, x: Float, y: Float, across: Boolean = false) {
        this.across = across
        this.zone = zone
        this.part = part
        fx = x
        fy = y
        val next = kindOf(zone)
        // A glide that began on the wallpaper keeps its cue even past "No wallpaper".
        if (next != kind && !(kind == Kind.Wall && zone == Zone.Background && gliding)) {
            kind = next
            presence.snapTo(0f)
        }
        gliding = true
        if (kind != Kind.None) presence.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        invalidate()
    }

    /** The finger lifted: the cue sinks away. */
    fun hide() {
        gliding = false
        presence.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        radius = theme.radiusSurface
        ring.color = theme.text
        ring.strokeWidth = d * RING_DP
        line.color = theme.text
        line.strokeWidth = d * LINE_DP
        disc.color = Theme.withAlpha(theme.surface, Globals.Alpha.GLASS)
        label.typeface = theme.regular
        label.textSize = theme.atReadingSize.em(Globals.Type.WHISPER)
        label.color = theme.text
        invalidate()
    }

    /** Along the wallpaper's row, or on a wallpaper, the background's cue names the effect being set; else it shows home's own colour. */
    private fun kindOf(zone: Zone) = when (zone) {
        Zone.Background -> if (across || theme?.tokens?.wallOn == true) Kind.Wall else Kind.Ground
        Zone.Hue -> Kind.Ground
        Zone.AppColor -> Kind.Colour
        Zone.MusicTint -> Kind.MusicTint
        Zone.AppRadius -> Kind.Corner
        Zone.IconColumns, Zone.IconSpread -> Kind.Note
        Zone.AppPadX, Zone.AppPadY, Zone.ClockDetail, Zone.ClockLines -> Kind.Space
        else -> Kind.None
    }

    override fun onDraw(canvas: Canvas) {
        val t = theme ?: return
        val p = presence.value
        if (p <= 0f || kind == Kind.None) return
        val size = SIZE_DP * d
        val cx = fx
        val cy = fy - LIFT_DP * d
        val save = canvas.save()
        val s = SCALE_FROM + (1f - SCALE_FROM) * p
        canvas.scale(s, s, cx, cy)
        val alpha = (p.coerceIn(0f, 1f) * OPAQUE).toInt()
        when (kind) {
            Kind.Colour -> {
                fillPaint.color = t.primary.color
                fillPaint.alpha = alpha
                ring.alpha = alpha
                canvas.drawCircle(cx, cy, size / 2f, fillPaint)
                canvas.drawCircle(cx, cy, size / 2f, ring)
            }
            Kind.Corner -> {
                plate(canvas, cx, cy, size, alpha)
                val arm = size * ARM_SHARE
                val r = minOf(t.radiusField, arm)
                // Drawn as a top-left corner, then mirrored to face the corner being held.
                canvas.scale(if (part.sx > 0) -1f else 1f, if (part.sy > 0) -1f else 1f, cx, cy)
                val left = cx - arm / 2f
                val top = cy - arm / 2f
                corner.rewind()
                corner.moveTo(left, top + arm)
                corner.lineTo(left, top + r)
                box.set(left, top, left + 2 * r, top + 2 * r)
                corner.arcTo(box, 180f, 90f, false)
                corner.lineTo(left + arm, top)
                line.alpha = alpha
                canvas.drawPath(corner, line)
            }
            Kind.Space -> {
                plate(canvas, cx, cy, size, alpha)
                val arm = size * ARM_SHARE
                val gap = gapOf(t, arm)
                val vertical = zone == Zone.AppPadY || zone == Zone.ClockLines
                line.alpha = alpha
                if (vertical) {
                    canvas.drawLine(cx - arm / 2f, cy - gap / 2f, cx + arm / 2f, cy - gap / 2f, line)
                    canvas.drawLine(cx - arm / 2f, cy + gap / 2f, cx + arm / 2f, cy + gap / 2f, line)
                } else {
                    canvas.drawLine(cx - gap / 2f, cy - arm / 2f, cx - gap / 2f, cy + arm / 2f, line)
                    canvas.drawLine(cx + gap / 2f, cy - arm / 2f, cx + gap / 2f, cy + arm / 2f, line)
                }
            }
            Kind.Ground -> ground(canvas, t, cx, cy, alpha)
            Kind.Wall -> wall(canvas, t, cx, cy, alpha)
            Kind.MusicTint -> musicTint(canvas, t, cx, cy, alpha)
            Kind.Note -> {
                pill(canvas, cx, cy, label.measureText(note), alpha)
                canvas.drawText(note, cx - label.measureText(note) / 2f, noteBase(), label)
            }
            Kind.None -> Unit
        }
        canvas.restoreToCount(save)
    }

    /**
     * Home's own colour: a dot of it, which of its three parts is being set and how much, and that as a
     * line along the pill's bottom edge. While the hue turns the dot is at its most vivid, so it can be
     * chosen on a home that has no colour yet.
     */
    private fun ground(canvas: Canvas, t: Theme, cx: Float, cy: Float, alpha: Int) {
        val k = t.tokens
        val name: String
        val amount: String
        val share: Float
        when {
            zone == Zone.Background -> { name = LIGHTNESS; share = k.light; amount = percent(share) }
            across -> { name = HUE; share = k.hue / FULL_TURN; amount = "  ${k.hue.roundToInt()}°" }
            else -> { name = SATURATION; share = k.sat; amount = percent(share) }
        }
        val dot = label.fontSpacing
        val gap = dot / 2f
        val nameW = label.measureText(name)
        pill(canvas, cx, cy, dot + gap + nameW + label.measureText(amount), alpha)
        var x = box.left + PILL_PAD_DP * d
        fillPaint.color = if (zone == Zone.Hue && across) Oklch.toArgb(HUE_LIGHT, Oklch.most(HUE_LIGHT, k.hue), k.hue) else t.bg
        fillPaint.alpha = alpha
        canvas.drawCircle(x + dot / 2f, box.centerY(), dot / 2f, fillPaint)
        canvas.drawCircle(x + dot / 2f, box.centerY(), dot / 2f, ring)
        x += dot + gap
        canvas.drawText(name, x, noteBase(), label)
        label.alpha = (alpha * Globals.Alpha.LIVE_DETAIL).toInt()
        canvas.drawText(amount, x + nameW, noteBase(), label)
        line.alpha = alpha
        val r = minOf(radius, box.height() / 2f)
        canvas.drawLine(box.left + r, box.bottom, box.left + r + (box.width() - 2 * r) * share, box.bottom, line)
    }

    private fun percent(share: Float) = "  ${(share * PERCENT).roundToInt()}%"

    /**
     * The wallpaper's cue: a glass pill with the effect's name and amount, a dot for each place along
     * the row (no wallpaper, then each effect; the one being set filled, the others brighter the more
     * of them the wallpaper wears) and a bar filling with the amount (up and down).
     */
    private fun wall(canvas: Canvas, t: Theme, cx: Float, cy: Float, alpha: Int) {
        val k = t.tokens
        val effect = WallEffect.at(k.wallFocus)
        val name = effect?.label ?: OFF
        val share = effect?.let { k.wallFx[it] } ?: 0f
        val amount = if (effect == null) "" else "  ${(share * PERCENT).roundToInt()}%"
        val textW = label.measureText(name) + label.measureText(amount)
        val dots = WallEffect.entries.size + 1
        val dot = DOT_DP * d
        val dotsW = dots * dot + (dots - 1) * dot
        val pad = PILL_PAD_DP * d
        val w = maxOf(textW, dotsW) + pad * 2
        val h = label.fontSpacing + dot * 2 + pad * 2
        box.set(cx - w / 2f, cy - h, cx + w / 2f, cy)
        disc.alpha = (alpha * Globals.Alpha.GLASS).toInt()
        ring.alpha = alpha
        val r = minOf(radius, h / 2f)
        canvas.drawRoundRect(box, r, r, disc)
        canvas.drawRoundRect(box, r, r, ring)
        label.alpha = alpha
        val base = box.top + pad - label.ascent()
        val x = cx - textW / 2f
        canvas.drawText(name, x, base, label)
        label.alpha = (alpha * Globals.Alpha.LIVE_DETAIL).toInt()
        canvas.drawText(amount, x + label.measureText(name), base, label)
        val dy = box.bottom - pad - dot / 2f
        var dx = cx - dotsW / 2f + dot / 2f
        for (i in 0 until dots) {
            fillPaint.color = t.text
            val worn = WallEffect.at(i)?.let { k.wallFx[it] } ?: 0f
            val faint = Globals.Alpha.DISABLED + (Globals.Alpha.LIVE_DETAIL - Globals.Alpha.DISABLED) * worn
            fillPaint.alpha = if (i == k.wallFocus) alpha else (alpha * faint).toInt()
            canvas.drawCircle(dx, dy, dot / 2f, fillPaint)
            dx += dot * 2
        }
        // the amount, as a line growing along the pill's bottom edge
        if (effect != null) {
            line.alpha = alpha
            val left = box.left + r
            canvas.drawLine(left, box.bottom, left + (box.width() - 2 * r) * share, box.bottom, line)
        }
    }

    /** A glass pill ([box]) round one line of text [textW] wide, standing on ([cx], [cy]). */
    private fun pill(canvas: Canvas, cx: Float, cy: Float, textW: Float, alpha: Int) {
        val pad = PILL_PAD_DP * d
        val w = textW + pad * 2
        val h = label.fontSpacing + pad * 2
        box.set(cx - w / 2f, cy - h, cx + w / 2f, cy)
        disc.alpha = (alpha * Globals.Alpha.GLASS).toInt()
        ring.alpha = alpha
        val r = minOf(radius, h / 2f)
        canvas.drawRoundRect(box, r, r, disc)
        canvas.drawRoundRect(box, r, r, ring)
        label.alpha = alpha
    }

    /** The baseline of a [pill]'s line. */
    private fun noteBase() = box.top + PILL_PAD_DP * d - label.ascent()

    /** Subtle cue in Music Mode when holding the background: album art drives hue, sideways sets tint. */
    private fun musicTint(canvas: Canvas, t: Theme, cx: Float, cy: Float, alpha: Int) {
        val share = t.tokens.wallFx[WallEffect.Tint]
        val amount = "  ${(share * PERCENT).roundToInt()}%"
        val textW = label.measureText(ALBUM_ART) + label.measureText(amount)
        pill(canvas, cx, cy, textW, alpha)
        val base = noteBase()
        val x = cx - textW / 2f
        canvas.drawText(ALBUM_ART, x, base, label)
        label.alpha = (alpha * Globals.Alpha.LIVE_DETAIL).toInt()
        canvas.drawText(amount, x + label.measureText(ALBUM_ART), base, label)
        line.alpha = alpha
        val r = minOf(radius, box.height() / 2f)
        val left = box.left + r
        canvas.drawLine(left, box.bottom, left + (box.width() - 2 * r) * share, box.bottom, line)
    }

    /** The glass disc a line cue sits on, so it reads over any home. */
    private fun plate(canvas: Canvas, cx: Float, cy: Float, size: Float, alpha: Int) {
        disc.alpha = (alpha * Globals.Alpha.GLASS).toInt()
        ring.alpha = alpha
        canvas.drawCircle(cx, cy, size / 2f, disc)
        canvas.drawCircle(cx, cy, size / 2f, ring)
    }

    /** How far apart the two bars stand: the edited value, as a share of its range, across the cue. */
    private fun gapOf(t: Theme, arm: Float): Float {
        val k = t.tokens
        val share = when (zone) {
            Zone.AppPadX -> (k.padX - Tokens.PAD_X_MIN) / (Tokens.PAD_X_MAX - Tokens.PAD_X_MIN)
            Zone.AppPadY -> (k.padY - Tokens.PAD_Y_MIN) / (Tokens.PAD_Y_MAX - Tokens.PAD_Y_MIN)
            Zone.ClockDetail -> k.clock.tracking / ClockSpec.TRACKING.lastIndex.toFloat()
            Zone.ClockLines -> k.clock.leading / ClockSpec.LEADING.lastIndex.toFloat()
            else -> 0f
        }
        return GAP_MIN_DP * d + (arm - GAP_MIN_DP * d) * share.coerceIn(0f, 1f)
    }

    private companion object {
        /** What the cue says at the row's first place. */
        const val OFF = "No wallpaper"
        const val LIGHTNESS = "Lightness"
        const val HUE = "Hue"
        const val SATURATION = "Saturation"
        const val FULL_TURN = 360f

        /** The lightness a hue is shown at to be chosen: where most of them are vivid. */
        const val HUE_LIGHT = 0.65f
        const val ALBUM_ART = "Album art · Tint"

        const val PRECISION = 0.001f
        const val OPAQUE = 255

        /** The cue's diameter, and how far above the finger it floats so the finger never covers it. */
        const val SIZE_DP = 44f
        const val LIFT_DP = 64f
        const val RING_DP = 1.5f
        const val LINE_DP = 2.5f

        /** A line cue's drawing spans this share of the disc. */
        const val ARM_SHARE = 0.5f

        /** The narrowest a gap cue draws, so two bars never merge into one. */
        const val GAP_MIN_DP = 3f

        /** The wallpaper cue: its effect dots' size and the pill's inner padding. */
        const val DOT_DP = 5f
        const val PILL_PAD_DP = 12f
        const val PERCENT = 100

        /** Grows from this size as it appears. */
        const val SCALE_FROM = 0.6f
    }
}
