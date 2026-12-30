package dev.bhavyam.min.ui.popup

/**
 * Where a menu's buttons go: side by side, as many to a row as fit, every row lined up to one side
 * (0 left · 1 centre · 2 right). Pure, so it is unit-tested.
 */
object ButtonFlow {

    /** Each button's place in the block they make together, and that block's size. */
    class Placed(val x: FloatArray, val row: IntArray, val rows: Int, val width: Float)

    fun of(widths: FloatArray, room: Float, gap: Float, side: Int): Placed {
        val n = widths.size
        val row = IntArray(n)
        val ends = ArrayList<Float>()
        val x = FloatArray(n)
        for (i in 0 until n) {
            val end = ends.lastOrNull()
            if (end == null || end + gap + widths[i] > room) {
                ends += widths[i]
            } else {
                x[i] = end + gap
                ends[ends.lastIndex] = end + gap + widths[i]
            }
            row[i] = ends.lastIndex
        }
        val width = ends.maxOrNull() ?: 0f
        for (i in 0 until n) x[i] += (width - ends[row[i]]) * side / 2f
        return Placed(x, row, ends.size, width)
    }
}
