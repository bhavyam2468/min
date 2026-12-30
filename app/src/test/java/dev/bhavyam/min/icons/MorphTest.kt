package dev.bhavyam.min.icons

import dev.bhavyam.min.icons.Morph.POINTS
import dev.bhavyam.min.icons.Morph.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MorphTest {

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float) = Stroke(FloatArray(2 * POINTS) {
        val t = it / 2 / (POINTS - 1f)
        if (it % 2 == 0) x0 + (x1 - x0) * t else y0 + (y1 - y0) * t
    }, closed = false)

    /** Round once from [turn], ending where it began. */
    private fun ring(turn: Int) = Stroke(FloatArray(2 * POINTS) {
        val a = 2 * PI * ((it / 2 + turn) % (POINTS - 1)) / (POINTS - 1)
        (12 + 8 * if (it % 2 == 0) cos(a) else sin(a)).toFloat()
    }, closed = true)

    @Test fun aLineDrawnTheOtherWayDoesNotFlip() {
        val a = line(0f, 0f, 10f, 0f)
        assertArrayEquals(a.xy, Morph.aligned(a, line(10f, 0f, 0f, 0f)), 0.001f)
    }

    @Test fun aLoopStartedElsewhereDoesNotSpin() {
        assertArrayEquals(ring(0).xy, Morph.aligned(ring(0), ring(11)), 0.01f)
    }

    @Test fun strokesPairWithTheNearestAndExtrasGrowFromAPoint() {
        val ways = Morph.ways(listOf(line(0f, 0f, 4f, 0f)), listOf(line(0f, 20f, 4f, 20f), line(0f, 1f, 4f, 1f)))
        assertEquals(2, ways.size)
        assertEquals(1f, ways[0].to[1])
        assertEquals(2f, ways[1].from[0], 0.001f)
        assertEquals(2f, ways[1].from[2 * POINTS - 2], 0.001f)
        assertEquals(20f, ways[1].to[1])
    }
}
