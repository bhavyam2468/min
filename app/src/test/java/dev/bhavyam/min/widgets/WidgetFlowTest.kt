package dev.bhavyam.min.widgets

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WidgetFlowTest {

    private class Placed(val column: IntArray, val row: IntArray, val rows: Int)

    private val flow = WidgetFlow()

    private fun place(columns: Int, vararg sizes: Pair<Int, Int>): Placed {
        val column = IntArray(sizes.size)
        val row = IntArray(sizes.size)
        val w = IntArray(sizes.size) { sizes[it].first }
        val h = IntArray(sizes.size) { sizes[it].second }
        return Placed(column, row, flow.place(columns, sizes.size, w, h, column, row))
    }

    @Test fun widgetsFlowInOrder() {
        val p = place(4, 2 to 1, 2 to 1, 2 to 1)
        assertArrayEquals(intArrayOf(0, 2, 0), p.column)
        assertArrayEquals(intArrayOf(0, 0, 1), p.row)
        assertEquals(2, p.rows)
    }

    @Test fun smallLaterOnesFillEarlierGaps() {
        val p = place(4, 3 to 1, 2 to 1, 1 to 1)
        assertArrayEquals(intArrayOf(0, 0, 3), p.column)
        assertArrayEquals(intArrayOf(0, 1, 0), p.row)
        assertEquals(2, p.rows)
    }

    @Test fun tooWideIsClampedToThePage() {
        val p = place(4, 9 to 2, 1 to 1)
        assertArrayEquals(intArrayOf(0, 0), p.column)
        assertArrayEquals(intArrayOf(0, 2), p.row)
        assertEquals(3, p.rows)
    }

    @Test fun anEmptyPageHasNoRows() {
        assertEquals(0, place(4).rows)
    }

    @Test fun nothingOverlapsOrLeavesThePage() {
        for (seed in 0 until 20) {
            val random = Random(seed)
            val columns = random.nextInt(3, 7)
            val sizes = Array(random.nextInt(1, 40)) { random.nextInt(1, 8) to random.nextInt(1, 5) }
            val p = place(columns, *sizes)
            val taken = HashSet<Pair<Int, Int>>()
            for (i in sizes.indices) {
                val across = minOf(sizes[i].first, columns)
                assertTrue(p.column[i] >= 0 && p.column[i] + across <= columns)
                assertTrue(p.row[i] + sizes[i].second <= p.rows)
                for (x in p.column[i] until p.column[i] + across) {
                    for (y in p.row[i] until p.row[i] + sizes[i].second) assertTrue(taken.add(x to y))
                }
            }
        }
    }

    @Test fun cellsAndLengthRoundTrip() {
        for (n in 1..12) assertEquals(n, WidgetFlow.cells(WidgetFlow.length(n, 83.3f, 11.7f), 83.3f, 11.7f))
        assertEquals(2, WidgetFlow.cells(101f, 100f, 10f))
        assertEquals(1, WidgetFlow.cells(0f, 100f, 10f))
    }
}
