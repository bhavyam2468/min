package dev.bhavyam.min.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IconGridTest {

    private fun grid(count: Int, columns: Int, spread: Float = 1f) =
        IconGrid.of(count, columns, spread, cell = 100, room = 900f, dots = 5, dotY = 220f)

    @Test
    fun atFullSpreadTheIconsStandOnTheDots() {
        val g = grid(8, 4)
        assertEquals(200f, g.pitchX, 0.01f)
        assertEquals(220f, g.pitchY, 0.01f)
        assertEquals(100 + 3 * 200, g.width)
    }

    @Test
    fun squeezedToTwoColumnsFourMakeASquare() {
        val g = grid(4, 2)
        assertEquals(2, g.columns)
        assertEquals(listOf(0, 200, 0, 200), (0 until 4).map { g.x(it, 0) })
        assertEquals(listOf(0, 0, 220, 220), (0 until 4).map(g::y))
    }

    @Test
    fun neverWiderThanTheRoom() {
        for (columns in 1..12) for (spread in listOf(0f, 0.5f, 1f)) assertTrue(grid(20, columns, spread).width <= 900)
    }

    @Test
    fun aShortLastLineFollowsTheSide() {
        val g = grid(5, 4)
        assertEquals(0, g.x(4, 0))
        assertEquals(300, g.x(4, 1))
        assertEquals(600, g.x(4, 2))
    }

    @Test
    fun aDropTakesThePlaceUnderIt() {
        val g = grid(8, 4)
        assertEquals(0, g.placeAt(-20f, 0f, 0))
        assertEquals(1, g.placeAt(60f, 50f, 0))
        assertEquals(4, g.placeAt(900f, 50f, 0))
        assertEquals(8, g.placeAt(900f, 900f, 0))
        assertEquals(0, grid(0, 4).placeAt(5f, 5f, 0))
    }

    @Test
    fun pastTheDotsOnlyTheLinesGoOnApartAndBelowSideBySideTheyCloseUp() {
        val dots = grid(8, 4)
        val far = grid(8, 4, spread = 2f)
        assertEquals(dots.pitchX, far.pitchX, 0.01f)
        assertEquals(dots.pitchY * 2f, far.pitchY, 0.01f)
        val side = grid(8, 4, spread = 0f)
        val near = grid(8, 4, spread = -0.6f)
        assertTrue(near.pitchX < side.pitchX && near.pitchY < side.pitchY)
        assertTrue(near.pitchY > 60f)
    }
}
