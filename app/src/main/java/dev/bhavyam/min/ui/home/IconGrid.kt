package dev.bhavyam.min.ui.home

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Where [count] icons of [cell] px stand: [columns] of them to a line, [pitchX] apart across and
 * [pitchY] down, a last line that isn't full lined up with the group's side of the screen (0 left ·
 * 1 centre · 2 right). Pure, so the group, the gap a carried icon opens and the drop all agree.
 */
data class IconGrid(val count: Int, val columns: Int, val cell: Int, val pitchX: Float, val pitchY: Float) {

    private val lines get() = (count + columns - 1) / columns

    val width get() = spanOf(minOf(count, columns))
    val height get() = if (count == 0) 0 else (cell + (lines - 1) * pitchY).roundToInt()

    /** The left edge of the [k]th icon in this grid's own coordinates, lined up to [side]. */
    fun x(k: Int, side: Int): Int {
        val line = k / columns
        val inLine = if (line == lines - 1) count - line * columns else columns
        return ((width - spanOf(inLine)) * side / 2f + (k % columns) * pitchX).roundToInt()
    }

    fun y(k: Int) = (k / columns * pitchY).roundToInt()

    /** Which place among the icons something dropped at ([x], [y]) takes: before the icon whose middle is right of it. */
    fun placeAt(x: Float, y: Float, side: Int): Int {
        if (count == 0) return 0
        val line = floor((y - cell / 2f) / pitchY + HALF).toInt().coerceIn(0, lines - 1)
        val first = line * columns
        val last = minOf(first + columns, count)
        for (k in first until last) if (x < x(k, side) + cell / 2f) return k
        return last
    }

    private fun spanOf(n: Int) = if (n == 0) 0 else (cell + (n - 1) * pitchX).roundToInt()

    companion object {
        private const val HALF = 0.5f

        /** Icons closest together stand this many cells apart. */
        private const val CLOSEST = 1.08f

        /** Each whole step of spread below side by side takes this share off that: icons have room round them to give. */
        private const val NEARER = 0.55f

        /** Within the dots, lines never stand further apart than this many columns do, however few dots go down. */
        private const val TALLEST = 1.25f

        /**
         * The grid for [count] icons in [columns], home being [room] px wide with its dots [dotX] and
         * [dotY] px apart: at a [spread] of 1 the icons stand as far apart as the dots, at 0 side by
         * side; below that nearer still, and past 1 only the lines go on apart. As many columns as fit.
         */
        fun of(count: Int, columns: Int, spread: Float, cell: Int, room: Float, dots: Int, dotY: Float): IconGrid {
            val closest = cell * CLOSEST * (1f + spread.coerceAtMost(0f) * NEARER)
            val apart = spread.coerceIn(0f, 1f)
            val dotX = (room - cell) / (dots - 1)
            val x = closest + (dotX - closest).coerceAtLeast(0f) * apart
            val y = (closest + (minOf(dotY, dotX * TALLEST) - closest).coerceAtLeast(0f) * apart) * (1f + (spread - 1f).coerceAtLeast(0f))
            val fit = floor((room - cell) / x + FIT_SLACK).toInt() + 1
            return IconGrid(count, columns.coerceIn(1, maxOf(1, fit)), cell, x, y)
        }

        /** Rounding never costs a column that fits exactly. */
        private const val FIT_SLACK = 0.001f
    }
}
