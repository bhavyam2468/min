package dev.bhavyam.min.theme

import android.graphics.Typeface
import android.util.DisplayMetrics
import android.util.TypedValue
import dev.bhavyam.min.Globals

/**
 * Everything the launcher paints with, derived from [Tokens] (Token Studio's colour engine, adapted
 * so home can be any colour, black with white text to begin with, and the greys lean towards its hue by `sat`).
 * Immutable: a token change produces a new Theme.
 */
class Theme private constructor(
    val tokens: Tokens,
    private val metrics: DisplayMetrics,
    val bg: Int,
    /** Grouped settings rows, sheets. */
    val surface: Int,
    /** Popups and other things that float. */
    val surface2: Int,
    val border: Int,
    val text: Int,
    val muted: Int,
    val primary: Role,
    val shadow: Int,
    val regular: Typeface,
    val strong: Typeface,
    /** For things that pick their own family or weight (the clock's pieces). */
    val fonts: Fonts,
) {
    /** The app colour and the pairs derived from it. */
    class Role(val color: Int, val on: Int, val soft: Int, val ink: Int, val gradientStart: Int, val gradientEnd: Int)

    /** What is painted behind home's names, and written on it. */
    val buttons = ButtonColours.of(tokens.ground, tokens.isDark, tokens.hue, maxOf(if (tokens.wallOn) 0f else tokens.sat, tokens.chroma / VIVID_CHROMA))

    fun argb(shade: Shade) = Oklch.toArgb(shade.light, shade.chroma, tokens.hue)

    val dark get() = tokens.isDark
    val appStyle get() = ButtonVariant.entries[tokens.appStyle]

    /** A text size in sp for a [Globals.Type] multiplier. */
    fun sp(multiplier: Float) = tokens.scale * multiplier

    /** Pixels for [em] multiples of the scale token (follows the user's font scale). */
    fun em(em: Float) = px(tokens.scale * em)

    private fun px(sp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)

    fun dp(dp: Float) = dp * metrics.density

    val isPill get() = tokens.radius >= Tokens.PILL_THRESHOLD

    /**
     * The corner of everything outside home's own rows (those scale with their text): the radius token
     * at the reading size, so the bar, cards, menus and tools match each other whatever home's scale
     * is. Fully round once it's a pill. For chips and buttons, which are never tall.
     */
    val radiusField get() = if (isPill) Float.MAX_VALUE else px(Globals.Type.READING_SCALE * tokens.radius)

    /**
     * Every surface (the search bar, result cards, widgets, settings cards and fields, the menu): the
     * corner the bar shows, so a tall card is rounded exactly like the bar's ends instead of swelling
     * into a stadium.
     */
    val radiusSurface get() = minOf(radiusField, dp(Globals.Space.FIELD_HEIGHT) / 2f)

    /**
     * What sits [gap] px inside a surface: close to the edge the two corners run parallel; further in,
     * it keeps [Globals.Space.INNER_ROUND] of the surface's corner, so it is as round as the surface looks.
     */
    fun radiusInside(gap: Float) = maxOf(radiusSurface - gap, radiusSurface * Globals.Space.INNER_ROUND)

    /**
     * Something small and [side] px high (an icon, a tick box, a switch): as round for its size as the
     * search bar is for its own, from square to a full circle.
     */
    fun radiusOf(side: Float) = side * radiusSurface / dp(Globals.Space.FIELD_HEIGHT)

    /** What sits inside a card (a result's ways, its level, its picture): one card padding in. */
    val radiusInner get() = radiusInside(dp(Globals.Space.CARD_PAD))

    /**
     * This look at the fixed reading size: search and settings keep one text size whatever home's
     * scale is, and one spacing whatever its rows' padding is, while still wearing its colours, typeface and shapes.
     */
    val atReadingSize: Theme by lazy {
        val plain = Globals.DEFAULT_TOKENS
        derive(tokens.copy(scale = Globals.Type.READING_SCALE, padX = plain.padX, padY = plain.padY), fonts, metrics, onGlass = true)
    }

    /** The same colours worn differently: this theme with [other] tokens. */
    fun wearing(other: Tokens) = derive(other, fonts, metrics)

    /** Frosted glass over a melted home: cards, and the bar that is typed into, a little clearer. */
    val glass get() = frost(Globals.Alpha.FROST)
    val glassBar get() = frost(Globals.Alpha.FROST_BAR)

    private fun frost(alpha: Float) = if (dark) withAlpha(text, alpha) else withAlpha(surface, Globals.Alpha.FROST_LIGHT)

    /** Layout density from the vertical padding token (1 at the default). */
    val density get() = (tokens.padY / BASE_PAD_Y).coerceIn(DENSITY_MIN, DENSITY_MAX)

    val elevation get() = dp(Globals.Space.ELEVATION)

    /** Press highlight: the text colour at low opacity, so it works on every surface. */
    val pressed get() = withAlpha(text, Globals.Alpha.PRESSED)

    companion object {
        private const val BASE_PAD_Y = 0.66f
        /** Apps this colourful (chroma) are as colourful as they need to be. */
        private const val VIVID_CHROMA = 0.2f

        /** How much of the background's colour gets into light text, and into dark at most: text stays text. */
        private const val TEXT_LEAN = 0.4f
        private const val TEXT_CHROMA = 0.06f

        /** A light background below this is a colour of its own rather than a paper: what is on it goes darker still. */
        private const val VIVID_LIGHT = 0.88f
        private const val DENSITY_MIN = 0.55f
        private const val DENSITY_MAX = 1.7f

        /** The strong weight sits this far above the body weight, within [STRONG_MIN]..[STRONG_MAX]. */
        private const val STRONG_OFFSET = 160
        private const val STRONG_MIN = 500
        private const val STRONG_MAX = 900

        /** Linear blend of two packed colours, alpha included (t = 0 → [a], 1 → [b]). */
        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int) = ((a shr shift and 0xFF) + ((b shr shift and 0xFF) - (a shr shift and 0xFF)) * t).toInt().coerceIn(0, 255) shl shift
            return ch(24) or ch(16) or ch(8) or ch(0)
        }

        fun withAlpha(color: Int, alpha: Float) = (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255 + 0.5f).toInt() shl 24)

        /** [onGlass]: quiet text is the text colour let through, so it stays as readable on any glow behind it. */
        fun derive(t: Tokens, fonts: Fonts, metrics: DisplayMetrics, onGlass: Boolean = false): Theme {
            val dark = t.isDark
            // Everything grey leans towards the background's hue as far as it does, so whatever the colour,
            // home is one palette; what stands on it keeps its distance from it, light or dark.
            val l = t.ground
            val h = t.hue
            val c = t.chroma
            fun ok(l: Float, c: Float, h: Float) = Oklch.toArgb(l, c, h)
            fun grey(l: Float, share: Float = 1f) = ok(l, Oklch.most(l, h) * t.sat * share, h)
            val rl = if (dark) maxOf(0.72f, l + 0.2f) else minOf(0.6f, l - 0.2f)
            val weight = t.weight.toInt()
            val text = if (dark) grey(1f - l * 0.13f, TEXT_LEAN) else ok(if (l < VIVID_LIGHT) 0.15f else 0.22f, minOf(Oklch.most(0.22f, h) * t.sat, TEXT_CHROMA), h)
            return Theme(
                tokens = t,
                metrics = metrics,
                bg = grey(l),
                surface = if (dark) grey(maxOf(0.17f + l * 0.3f, l + 0.06f)) else grey(minOf(l + 0.047f, 0.99f)),
                surface2 = if (dark) grey(maxOf(0.27f + l * 0.3f, l + 0.12f)) else grey(l - 0.025f),
                border = if (dark) grey(maxOf(0.33f + l * 0.3f, l + 0.16f)) else grey(l - 0.085f),
                text = text,
                muted = if (onGlass) withAlpha(text, Globals.Alpha.LABEL) else if (dark) grey(0.6f + l * 0.4f) else grey(minOf(0.5f, l - 0.3f)),
                primary = Role(
                    color = ok(rl, c, h),
                    on = if (dark) ok(0.2f, c * 0.4f, h) else ok(0.99f, 0f, 0f),
                    soft = if (dark) ok(maxOf(0.31f, l + 0.1f), c * 0.45f, h) else ok(if (l < VIVID_LIGHT) l - 0.07f else 0.935f, c * 0.3f, h),
                    ink = if (dark) ok(maxOf(0.84f, l + 0.32f), c * 0.9f, h) else ok(minOf(0.47f, l - 0.3f), c, h),
                    gradientStart = ok(rl + 0.04f, c, h - 14f),
                    gradientEnd = ok(rl - 0.05f, c * 1.05f, h + 40f),
                ),
                shadow = if (dark) Oklch.toArgb(0.04f, 0f, 0f, 0.7f) else Oklch.toArgb(0.25f, 0.03f, h, 0.32f),
                regular = fonts.typeface(t.font, weight),
                strong = fonts.typeface(t.font, (weight + STRONG_OFFSET).coerceIn(STRONG_MIN, STRONG_MAX)),
                fonts = fonts,
            )
        }
    }
}
