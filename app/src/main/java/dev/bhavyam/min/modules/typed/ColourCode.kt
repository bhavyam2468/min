package dev.bhavyam.min.modules.typed

import dev.bhavyam.min.core.CopyAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A typed colour (`#f80`, `#ff8800`, `#ff880080`, `rgb(255, 136, 0)`): shown as a swatch beside its
 * hex code, with its RGB and HSL beneath, each a tap from the clipboard.
 */
internal class ColourCode : SearchItem {
    override val id = "typed:colour"
    override var title = ""
        private set
    override val detail = "Colour"
    override var summary: String? = null
        private set
    override var swatch: Int? = null
        private set
    override val keys = emptyArray<SearchKey>()

    private var rgb = ""
    private var hsl = ""

    override val actions = listOf(
        CopyAction.of("copy_hex", "Copy hex") { title },
        CopyAction.of("copy_rgb", "Copy RGB") { rgb },
        CopyAction.of("copy_hsl", "Copy HSL") { hsl },
    )

    /** Whether [text] is a colour; if so, this item now shows it. */
    fun read(text: String): Boolean {
        val argb = parse(text) ?: return false
        swatch = argb
        title = hex(argb)
        rgb = rgb(argb)
        hsl = hsl(argb)
        summary = "$rgb\n$hsl"
        return true
    }

    companion object {
        /** [text] as an ARGB colour, or null: `#` and 3, 4, 6 or 8 hex digits, or `rgb(…)` / `rgba(…)`. */
        fun parse(text: String): Int? {
            val t = text.trim().lowercase(Locale.ROOT)
            return if (t.startsWith("#")) fromHex(t.substring(1)) else fromRgb(t)
        }

        private fun fromHex(digits: String): Int? {
            if (digits.any { Character.digit(it, HEX) < 0 }) return null
            val long = when (digits.length) {
                SHORT, SHORT_ALPHA -> digits.map { "$it$it" }.joinToString("")
                LONG, LONG_ALPHA -> digits
                else -> return null
            }
            val rgb = long.substring(0, LONG).toLong(HEX).toInt()
            val alpha = if (long.length == LONG_ALPHA) long.substring(LONG).toInt(HEX) else OPAQUE
            return (alpha shl ALPHA_SHIFT) or rgb
        }

        private fun fromRgb(t: String): Int? {
            val match = RGB.matchEntire(t) ?: return null
            val (r, g, b) = (1..CHANNELS).map { match.groupValues[it].toInt() }
            if (r > OPAQUE || g > OPAQUE || b > OPAQUE) return null
            val a = match.groupValues[CHANNELS + 1].takeIf { it.isNotEmpty() }?.toFloatOrNull() ?: 1f
            if (a !in 0f..1f) return null
            return ((a * OPAQUE).roundToInt() shl ALPHA_SHIFT) or (r shl RED_SHIFT) or (g shl GREEN_SHIFT) or b
        }

        fun hex(argb: Int): String {
            val rgb = String.format(Locale.ROOT, "#%06X", argb and RGB_MASK)
            val alpha = argb ushr ALPHA_SHIFT
            return if (alpha == OPAQUE) rgb else rgb + String.format(Locale.ROOT, "%02X", alpha)
        }

        fun rgb(argb: Int): String {
            val (r, g, b) = channels(argb)
            val alpha = argb ushr ALPHA_SHIFT
            return if (alpha == OPAQUE) "rgb($r, $g, $b)" else "rgba($r, $g, $b, ${alphaText(alpha)})"
        }

        fun hsl(argb: Int): String {
            val (r, g, b) = channels(argb).map { it / OPAQUE.toFloat() }
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val l = (max + min) / 2f
            val d = max - min
            val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
            val h = when {
                d == 0f -> 0f
                max == r -> DEGREES_PER_SIXTH * (((g - b) / d).mod(SIXTHS))
                max == g -> DEGREES_PER_SIXTH * ((b - r) / d + 2f)
                else -> DEGREES_PER_SIXTH * ((r - g) / d + 4f)
            }
            val body = "${h.roundToInt() % FULL_TURN}, ${(s * PERCENT).roundToInt()}%, ${(l * PERCENT).roundToInt()}%"
            val alpha = argb ushr ALPHA_SHIFT
            return if (alpha == OPAQUE) "hsl($body)" else "hsla($body, ${alphaText(alpha)})"
        }

        private fun channels(argb: Int) = listOf((argb shr RED_SHIFT) and OPAQUE, (argb shr GREEN_SHIFT) and OPAQUE, argb and OPAQUE)

        /** Alpha as CSS writes it: 0 to 1, two decimals at most. */
        private fun alphaText(alpha: Int) = String.format(Locale.ROOT, "%.2f", alpha / OPAQUE.toFloat()).trimEnd('0').trimEnd('.')

        private val RGB = Regex("rgba?\\(\\s*(\\d{1,3})\\s*[, ]\\s*(\\d{1,3})\\s*[, ]\\s*(\\d{1,3})\\s*(?:[,/]\\s*([0-9.]+)\\s*)?\\)")
        private const val HEX = 16
        private const val SHORT = 3
        private const val SHORT_ALPHA = 4
        private const val LONG = 6
        private const val LONG_ALPHA = 8
        private const val CHANNELS = 3
        private const val OPAQUE = 255
        private const val ALPHA_SHIFT = 24
        private const val RED_SHIFT = 16
        private const val GREEN_SHIFT = 8
        private const val RGB_MASK = 0xFFFFFF
        private const val DEGREES_PER_SIXTH = 60f
        private const val SIXTHS = 6f
        private const val FULL_TURN = 360
        private const val PERCENT = 100f
    }
}
