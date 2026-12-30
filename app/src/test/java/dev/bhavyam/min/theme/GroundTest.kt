package dev.bhavyam.min.theme

import dev.bhavyam.min.Globals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's own colour: any a screen can show, with text that reads on it. */
class GroundTest {

    /** The lightness and saturation that give [argb], and the colour they give back. */
    private fun reached(argb: Int): Pair<Tokens, Int> {
        val lch = FloatArray(3).also { Oklch.fromArgb(argb, it) }
        val sat = (lch[1] / Oklch.most(lch[0], lch[2])).coerceIn(0f, 1f)
        val light = (lch[0] - 0.2f * sat) / (1f - 0.2f * sat)
        val t = Globals.DEFAULT_TOKENS.copy(hue = lch[2], light = light, sat = sat)
        return t to Oklch.toArgb(t.ground, Oklch.most(t.ground, t.hue) * t.sat, t.hue)
    }

    private fun near(a: Int, b: Int) = listOf(16, 8, 0).all { kotlin.math.abs((a shr it and 0xFF) - (b shr it and 0xFF)) <= 4 }

    @Test
    fun theColoursOfTheFilmCanAllBeReached() {
        for (c in listOf(RED, YELLOW, TEAL, COBALT, CREAM, PURPLE)) {
            val (t, got) = reached(c)
            assertTrue("%08x came out as %08x".format(c, got), near(c, got))
            assertTrue("lightness ${t.light}", t.light in 0f..1f)
        }
    }

    @Test
    fun textIsDarkOnRedAndYellowAndLightOnTealAndCobalt() {
        for (c in listOf(RED, YELLOW, CREAM)) assertFalse("%08x".format(c), reached(c).first.isDark)
        for (c in listOf(TEAL, COBALT, PURPLE)) assertTrue("%08x".format(c), reached(c).first.isDark)
    }

    @Test
    fun blackIsBlackAndWhiteIsWhite() {
        assertEquals(0f, Globals.DEFAULT_TOKENS.ground, 0f)
        assertEquals(0f, Oklch.most(0f, 30f), 0f)
        assertEquals(0f, Oklch.most(1f, 30f), 0f)
    }

    @Test
    fun looksKeptBeforeStayAsLightAsTheyWere() {
        assertEquals(0f, Tokens.oldLight(0f), 1e-4f)
        assertEquals(0.24f, Tokens.oldLight(0.4f), 1e-3f)
        assertEquals(0.93f, Tokens.oldLight(0.85f), 0.01f)
        assertEquals(0.96f, Tokens.oldLight(1f), 1e-3f)
    }

    private companion object {
        const val RED = 0xFFE23B32.toInt()
        const val YELLOW = 0xFFEAB932.toInt()
        const val TEAL = 0xFF36807F.toInt()
        const val COBALT = 0xFF1D2F8F.toInt()
        const val CREAM = 0xFFEDE7D9.toInt()
        const val PURPLE = 0xFF634A94.toInt()
    }
}
