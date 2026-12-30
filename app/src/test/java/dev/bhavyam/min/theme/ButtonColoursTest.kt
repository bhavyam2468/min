package dev.bhavyam.min.theme

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonColoursTest {

    private val hues = (0 until 360 step 15).map { it.toFloat() }

    /** Every background there is: its lightness, and whether its text is light. */
    private val grounds = (0..97).map { it / 100f }.map { it to (it < 0.58f) }

    @Test
    fun aColouredHomeNeverHasDullButtons() {
        for ((ground, dark) in grounds) for (hue in hues) for (vivid in listOf(0.05f, 0.4f, 1f)) {
            val b = ButtonColours.of(ground, dark, hue, vivid)
            for (s in listOf(b.solid, b.soft)) assertTrue("$ground $hue $vivid $s", s.chroma >= Oklch.most(s.light, hue) * 0.69f)
        }
    }

    @Test
    fun buttonsStandApartFromHomeAndTheirWordsFromThem() {
        for ((ground, dark) in grounds) for (hue in hues) for (vivid in listOf(0f, 0.3f, 1f)) {
            val b = ButtonColours.of(ground, dark, hue, vivid)
            assertTrue("solid on $ground", abs(b.solid.light - ground) >= 0.075f)
            assertTrue("soft on $ground: ${b.soft.light}", abs(b.soft.light - ground) >= 0.059f)
            for (s in listOf(b.solid, b.soft)) assertTrue("words on ${s.light}", abs(b.on(s).light - s.light) >= 0.36f)
        }
    }

    @Test
    fun aBlackAndWhiteHomeHasBlackAndWhiteOnes() {
        val b = ButtonColours.of(0f, true, 30f, 0f)
        assertEquals(0f, b.solid.chroma, 0f)
        assertTrue(b.solid.light > 0.9f && b.on(b.solid).light < 0.3f)
    }

    @Test
    fun looksKeptBeforeTheGradientWentStillOpen() {
        assertEquals(ButtonVariant.Solid.ordinal, ButtonVariant.placeOf(5))
        assertEquals(ButtonVariant.Muted.ordinal, ButtonVariant.placeOf(6))
        for (v in ButtonVariant.entries) assertEquals(v.ordinal, ButtonVariant.placeOf(v.id))
    }
}
