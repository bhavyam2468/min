package dev.bhavyam.min.theme

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * What a picture looks like, for the colours that go with it: how [light] it is on the whole, and the
 * [hue] and vividness ([chroma]) of its vivid parts (0 when it has none).
 */
class PhotoColours(val light: Float, val hue: Float, val chroma: Float) {

    /** Near enough the same to be one picture in two sizes. */
    fun isLike(other: PhotoColours) = abs(light - other.light) < ALIKE && abs(chroma - other.chroma) < ALIKE

    companion object {
        fun of(picture: Bitmap): PhotoColours {
            // A picture kept on the graphics card can't be read pixel by pixel.
            val readable = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
            val small = Bitmap.createScaledBitmap(readable, SAMPLE, SAMPLE, true)
            val pixels = IntArray(SAMPLE * SAMPLE)
            small.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
            return of(pixels)
        }

        /**
         * The hue most of the picture's vivid parts share, not their average, which can be a colour that
         * isn't in it. Too few of them (a black and white photo's faint casts) and it has none.
         */
        internal fun of(pixels: IntArray): PhotoColours {
            val lch = FloatArray(3)
            val weight = FloatArray(HUES)
            var light = 0f
            var vivid = 0
            for (p in pixels) {
                Oklch.fromArgb(p, lch)
                light += lch[0]
                if (lch[1] < VIVID) continue
                weight[slotOf(lch[2])] += lch[1]
                vivid++
            }
            light /= pixels.size
            if (vivid < pixels.size * LEAST_SHARE) return PhotoColours(light, 0f, 0f)
            val best = weight.indices.maxBy { weight[(it + HUES - 1) % HUES] + weight[it] + weight[(it + 1) % HUES] }
            var x = 0.0
            var y = 0.0
            var chroma = 0f
            var count = 0
            for (p in pixels) {
                Oklch.fromArgb(p, lch)
                if (lch[1] < VIVID) continue
                val apart = Math.floorMod(slotOf(lch[2]) - best, HUES)
                if (apart > 1 && apart < HUES - 1) continue
                val rad = Math.toRadians(lch[2].toDouble())
                x += lch[1] * cos(rad)
                y += lch[1] * sin(rad)
                chroma += lch[1]
                count++
            }
            val hue = ((Math.toDegrees(atan2(y, x)) + FULL_TURN) % FULL_TURN).toFloat()
            return PhotoColours(light, hue, chroma / count)
        }

        private fun slotOf(hue: Float) = (hue / FULL_TURN.toFloat() * HUES).toInt().coerceIn(0, HUES - 1)

        /** Colours are read from a SAMPLE × SAMPLE thumbnail. */
        private const val SAMPLE = 24

        /** Pixels at least this vivid (OKLCH chroma) say what hue the picture is. */
        private const val VIVID = 0.05f

        /** The share of the picture that has to be that vivid for it to have a colour at all. */
        private const val LEAST_SHARE = 0.03f

        /** Hues are told apart in this many slots; the strongest and its neighbours are the picture's. */
        private const val HUES = 24
        private const val ALIKE = 0.015f
        private const val FULL_TURN = 360.0
    }
}
