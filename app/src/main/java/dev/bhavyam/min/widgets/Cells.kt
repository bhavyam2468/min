package dev.bhavyam.min.widgets

/** The page's measure: cells [wide] by [tall] px with [gap] px between them, [columns] across. */
class Cells(val wide: Float, val tall: Float, val gap: Float, val columns: Int) {
    fun width(cells: Int) = WidgetFlow.length(cells, wide, gap)
    fun height(cells: Int) = WidgetFlow.length(cells, tall, gap)
}

/** A widget's size in cells: what it starts at, and the range it can be resized within. */
data class Spans(val w: Int, val h: Int, val minW: Int, val minH: Int, val maxW: Int, val maxH: Int) {

    /** The size nearest [w] × [h] this widget can have on a page [columns] wide. */
    fun nearest(w: Int, h: Int, columns: Int): Pair<Int, Int> {
        val least = minW.coerceAtMost(columns)
        return w.coerceIn(least, maxW.coerceIn(least, columns)) to h.coerceIn(minH, maxOf(minH, maxH))
    }
}
