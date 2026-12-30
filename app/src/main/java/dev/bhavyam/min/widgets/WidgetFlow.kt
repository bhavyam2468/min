package dev.bhavyam.min.widgets

import kotlin.math.ceil
import kotlin.math.max

/**
 * How widgets flow into the page's grid: each takes the first free place, reading rows top to bottom
 * and then left to right, so small later ones fill earlier gaps. Plain Kotlin, unit-tested.
 */
class WidgetFlow {

    /** Which cells are taken, row after row. Kept, and only grown, so placing allocates nothing. */
    private var taken = BooleanArray(START_CELLS)

    /**
     * Places [count] widgets of [w] by [h] cells on a page [columns] wide, writing where each starts
     * into [outColumn] and [outRow]. Returns the number of rows used.
     */
    fun place(columns: Int, count: Int, w: IntArray, h: IntArray, outColumn: IntArray, outRow: IntArray): Int {
        val wide = max(columns, 1)
        // Stacked one under another is the tallest the page can get.
        var most = 0
        for (i in 0 until count) most += max(h[i], 1)
        if (taken.size < most * wide) taken = BooleanArray(most * wide)
        taken.fill(false)
        var rows = 0
        for (i in 0 until count) {
            val across = w[i].coerceIn(1, wide)
            val down = max(h[i], 1)
            var column = 0
            var row = 0
            while (!free(wide, column, row, across, down)) {
                if (++column > wide - across) {
                    column = 0
                    row++
                }
            }
            for (y in row until row + down) taken.fill(true, y * wide + column, y * wide + column + across)
            outColumn[i] = column
            outRow[i] = row
            rows = max(rows, row + down)
        }
        return rows
    }

    private fun free(wide: Int, column: Int, row: Int, across: Int, down: Int): Boolean {
        for (y in row until row + down) {
            for (x in column until column + across) if (taken[y * wide + x]) return false
        }
        return true
    }

    companion object {
        private const val START_CELLS = 64

        /** Float error that must not cost a whole extra cell. */
        private const val SLACK = 0.001f

        /** The fewest cells that hold [length], with [gap] between neighbouring cells. */
        fun cells(length: Float, cell: Float, gap: Float): Int =
            max(ceil((length + gap) / (cell + gap) - SLACK).toInt(), 1)

        /** How long [cells] cells are, with the gaps between them. */
        fun length(cells: Int, cell: Float, gap: Float): Float = cells * cell + (cells - 1) * gap
    }
}
