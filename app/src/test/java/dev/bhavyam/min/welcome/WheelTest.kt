package dev.bhavyam.min.welcome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelTest {
    private val eps = 1e-4f

    @Test
    fun theWheelHasNoEnds() {
        assertEquals(-1f, Wheel.offset(6, 0f, 7), eps)
        assertEquals(1f, Wheel.offset(0, 6f, 7), eps)
        assertEquals(0.5f, Wheel.offset(1, -6.5f, 7), eps)
        assertEquals(6, Wheel.top(-1f, 7))
        assertEquals(0, Wheel.top(14.2f, 7))
    }

    @Test
    fun itRestsOnACardAndAFlickGoesOnlySoFar() {
        assertEquals(1f, Wheel.rest(0.6f, 0f, 0f), eps)
        assertEquals(0f, Wheel.rest(0.3f, 0f, 0f), eps)
        assertEquals(1f, Wheel.rest(0.2f, 5f, 0f), eps)
        assertEquals(2f, Wheel.rest(0.4f, 90f, 0f), eps)
        assertEquals(-2f, Wheel.rest(-0.4f, -90f, 0f), eps)
    }

    @Test
    fun cardsBesideTheTopSitLowerOnBothSidesAlike() {
        assertEquals(0f, Wheel.y(0f), eps)
        assertTrue(Wheel.y(1f) > 0f)
        assertEquals(Wheel.y(1f), Wheel.y(-1f), eps)
        assertEquals(-Wheel.x(1f), Wheel.x(-1f), eps)
    }

    @Test
    fun onlyAHardThrowSpinsAndItAlwaysStopsOnACard() {
        assertEquals(null, Wheel.spin(0f, 3f, 0.5f))
        for (thrown in listOf(5f, 8f, 14f, 60f, -9f)) for (chance in listOf(0f, 0.37f, 1f)) {
            val s = Wheel.spin(0.3f, thrown, chance)!!
            assertEquals(s.to, Math.round(s.to).toFloat(), 0f)
            assertTrue("$thrown goes its own way", (s.to - 0.3f) * thrown > 0f)
            // Slowing evenly from the start: it never speeds up first, nor turns back.
            assertEquals(Math.abs(s.speed), Math.sqrt(s.slowing.toDouble()).toFloat() * Math.abs(s.to - 0.3f), 0.01f)
        }
    }

    @Test
    fun chanceDecidesWhereItStops() {
        assertTrue((0..10).map { Wheel.spin(0f, 9f, it / 10f)!!.to }.distinct().size >= 4)
    }

    @Test
    fun cardsNeverTouch() {
        // As the view lays them out, in screen widths: a card this wide and tall, the next one this far round.
        val half = 0.53f / 2f
        val tall = half * 2340f / 1080f
        val radius = 0.665f / Wheel.x(1f)
        val a = Math.toRadians(Wheel.STEP.toDouble())
        for (corner in listOf(-tall, tall)) {
            val x = Wheel.x(1f) * radius - half * Math.cos(a) - corner * Math.sin(a)
            assertTrue("a gap at $corner: ${x - half}", x - half > 0.03)
        }
    }
}
