package dev.bhavyam.min.ui.popup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ButtonFlowTest {

    private val widths = floatArrayOf(100f, 80f, 90f)

    private fun flow(room: Float, side: Int) = ButtonFlow.of(widths, room, 10f, side)

    @Test fun allInOneRowWhenTheyFit() {
        val f = flow(290f, side = 0)
        assertEquals(1, f.rows)
        assertEquals(290f, f.width)
        assertArrayEquals(floatArrayOf(0f, 110f, 200f), f.x, 0f)
    }

    @Test fun whatDoesNotFitStartsTheNextRowOnTheSameSide() {
        assertArrayEquals(intArrayOf(0, 0, 1), flow(200f, side = 0).row)
        assertArrayEquals(floatArrayOf(0f, 110f, 0f), flow(200f, side = 0).x, 0f)
        assertArrayEquals(floatArrayOf(0f, 110f, 50f), flow(200f, side = 1).x, 0f)
        assertArrayEquals(floatArrayOf(0f, 110f, 100f), flow(200f, side = 2).x, 0f)
    }

    @Test fun oneTooWideHasARowToItself() {
        assertArrayEquals(intArrayOf(0, 1, 2), flow(60f, side = 0).row)
    }
}
