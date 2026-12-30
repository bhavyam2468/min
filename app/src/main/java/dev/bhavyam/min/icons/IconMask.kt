package dev.bhavyam.min.icons

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * Finds the drawing inside a colourful icon: which of its pixels are the mark and which are only what
 * it stands on, as one alpha per pixel. Pure arithmetic on [SIDE]-square ARGB pixels, so it is tested
 * without a phone.
 */
object IconMask {
    const val SIDE = 192

    /** The drawing's coverage (0 … 1 per pixel) and the box it fills, edges included. */
    class Mark(val alpha: FloatArray, val left: Int, val top: Int, val right: Int, val bottom: Int, val fill: Float) {
        /**
         * How large the longer side is drawn, as a share of the icon's size: a solid tile looks bigger
         * than a thin line of the same width, so it is drawn a little smaller and they weigh the same.
         */
        val scale get() = (BALANCED * (EVEN_FILL / fill).pow(FILL_POWER)).coerceIn(SMALLEST, 1f)
    }

    /** A single-colour icon its app drew for this very purpose: its shape as it is. */
    fun ofShape(pixels: IntArray): Mark? = mark(FloatArray(pixels.size) { alpha(pixels[it]) }, MOST_SHAPE)

    /** What stands out in [whole] from the [ground] behind it, pixel by pixel. */
    fun against(whole: IntArray, ground: IntArray): Mark? = contrast(whole) { ground[it] }?.let { mark(it, MOST) }

    /** A picture with nothing said about its parts: its own outline if it has one, else what differs from its main colour. */
    fun ofPicture(pixels: IntArray): Mark? {
        mark(FloatArray(pixels.size) { alpha(pixels[it]) }, MOST)?.let { return it }
        val main = mainColour(pixels) ?: return null
        return mark(contrast(pixels) { main } ?: return null, MOST)
    }

    private inline fun contrast(pixels: IntArray, ground: (Int) -> Int): FloatArray? {
        val out = FloatArray(pixels.size)
        var peak = 0f
        for (i in pixels.indices) {
            val a = alpha(pixels[i])
            if (a <= 0f) continue
            out[i] = distance(pixels[i], ground(i)) * a
            if (out[i] > peak) peak = out[i]
        }
        if (peak < FAINTEST) return null
        for (i in out.indices) out[i] = smooth((out[i] / peak - GROUND) / (DRAWN - GROUND))
        return out
    }

    /** Null when too little or too much is covered to be a drawing ([most] of the square). */
    private fun mark(alpha: FloatArray, most: Float): Mark? {
        var sum = 0f
        var l = SIDE
        var t = SIDE
        var r = -1
        var b = -1
        for (i in alpha.indices) {
            val a = alpha[i]
            sum += a
            if (a < SEEN) continue
            val x = i % SIDE
            val y = i / SIDE
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
        }
        val share = sum / alpha.size
        if (r < l || share < LEAST || share > most) return null
        val area = (r - l + 1f) * (b - t + 1f)
        return Mark(alpha, l, t, r + 1, b + 1, (sum / area).coerceIn(LEAST, 1f))
    }

    /** The colour most of the picture is, to the nearest sixteenth. */
    private fun mainColour(pixels: IntArray): Int? {
        val counts = IntArray(BUCKETS)
        val example = IntArray(BUCKETS)
        for (p in pixels) {
            if (alpha(p) < 1f) continue
            val k = (p shr 20 and 0xF shl 8) or (p shr 12 and 0xF shl 4) or (p shr 4 and 0xF)
            counts[k]++
            example[k] = p
        }
        val best = counts.indices.maxBy { counts[it] }
        return if (counts[best] == 0) null else example[best]
    }

    private fun alpha(p: Int) = (p ushr 24) / BYTE

    private fun distance(a: Int, b: Int) = max(
        abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)),
        max(abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)), abs((a and 0xFF) - (b and 0xFF))),
    ) / BYTE

    private fun smooth(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    private const val BYTE = 255f
    private const val BUCKETS = 4096

    /** A pixel this much there counts towards the drawing's box. */
    private const val SEEN = 0.35f

    /** Shares of the square a drawing covers: less is a speck, more is a tile and not a drawing. */
    private const val LEAST = 0.015f
    private const val MOST = 0.6f
    private const val MOST_SHAPE = 0.95f

    /** The least contrast there has to be at all, and where it turns from ground into drawing (shares of the strongest). */
    private const val FAINTEST = 0.12f
    private const val GROUND = 0.25f
    private const val DRAWN = 0.65f

    /** Optical weight: a drawing filling [EVEN_FILL] of its box is drawn at [BALANCED] of the size. */
    private const val EVEN_FILL = 0.5f
    private const val BALANCED = 0.9f
    private const val FILL_POWER = 0.25f
    private const val SMALLEST = 0.76f
}
