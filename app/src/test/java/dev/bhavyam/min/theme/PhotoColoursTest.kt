package dev.bhavyam.min.theme

import dev.bhavyam.min.Globals
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoColoursTest {

    private val grey = 0xFF808080.toInt()
    private val red = Oklch.toArgb(0.6f, 0.2f, 25f)
    private val green = Oklch.toArgb(0.6f, 0.15f, 145f)

    private fun picture(vararg parts: Pair<Int, Int>) = parts.flatMap { (colour, n) -> List(n) { colour } }.toIntArray()

    @Test fun blackAndWhiteHasNoColourDespiteAFewStrayPixels() {
        assertEquals(0f, PhotoColours.of(picture(grey to 570, red to 6)).chroma)
    }

    @Test fun twoColoursGiveTheStrongerNotTheirMix() {
        val c = PhotoColours.of(picture(red to 300, green to 200, grey to 76))
        assertTrue("hue ${c.hue}", abs(c.hue - 25f) < 5f)
    }

    @Test fun aGreyPhotoTakesTheLastColourAway() {
        val red = Globals.DEFAULT_TOKENS.copy(hue = 25f, chroma = 0.2f, wallFocus = 1)
        assertEquals(0f, red.withPhoto(PhotoColours(0.5f, 0f, 0f), show = true).chroma)
    }
}
