package dev.bhavyam.min.theme

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Perceptual OKLCH ↔ packed sRGB, ported from Token Studio's colour engine (gamut clipped per channel). */
object Oklch {

    fun toArgb(l: Float, c: Float, h: Float, alpha: Float = 1f): Int {
        val lightness = l.coerceIn(0f, 1f).toDouble()
        val chroma = c.coerceAtLeast(0f).toDouble()
        val rad = Math.toRadians(h.toDouble())
        val a = chroma * cos(rad)
        val b = chroma * sin(rad)
        val lc = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val mc = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val sc = (lightness - 0.0894841775 * a - 1.291485548 * b).pow(3)
        val r = 4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc
        val g = -1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc
        val bl = -0.0041960863 * lc - 0.7034186147 * mc + 1.707614701 * sc
        return (channel(alpha.toDouble(), linear = false) shl 24) or
            (channel(r) shl 16) or (channel(g) shl 8) or channel(bl)
    }

    /** The most vivid (chroma) [h] can be at lightness [l] and still be a colour a screen can show. */
    fun most(l: Float, h: Float): Float {
        if (l <= 0f || l >= 1f) return 0f
        val rad = Math.toRadians(h.toDouble())
        val a = cos(rad)
        val b = sin(rad)
        var low = 0f
        var high = MOST_CHROMA
        repeat(HALVINGS) {
            val mid = (low + high) / 2f
            if (shows(l.toDouble(), mid * a, mid * b)) low = mid else high = mid
        }
        return low
    }

    private fun shows(l: Double, a: Double, b: Double): Boolean {
        val lc = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val mc = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val sc = (l - 0.0894841775 * a - 1.291485548 * b).pow(3)
        return 4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc in SHOWN &&
            -1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc in SHOWN &&
            -0.0041960863 * lc - 0.7034186147 * mc + 1.707614701 * sc in SHOWN
    }

    /** No sRGB colour is more vivid than this, and halving the range this often finds the edge closely enough. */
    private const val MOST_CHROMA = 0.34f
    private const val HALVINGS = 10
    private val SHOWN = -0.0005..1.0005

    /** [argb]'s lightness, chroma and hue (degrees), into [out]. */
    fun fromArgb(argb: Int, out: FloatArray) {
        val r = linear((argb shr 16) and 0xFF)
        val g = linear((argb shr 8) and 0xFF)
        val b = linear(argb and 0xFF)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val lab = 0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s
        val a = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s
        val bb = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s
        out[0] = lab.toFloat()
        out[1] = hypot(a, bb).toFloat()
        out[2] = ((Math.toDegrees(atan2(bb, a)) + FULL_TURN) % FULL_TURN).toFloat()
    }

    private fun linear(c: Int): Double {
        val x = c / 255.0
        return if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
    }

    private const val FULL_TURN = 360.0

    private fun channel(v: Double, linear: Boolean = true): Int {
        val x = v.coerceIn(0.0, 1.0)
        val encoded = if (!linear) x else if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055
        return (encoded * 255 + 0.5).toInt()
    }
}
