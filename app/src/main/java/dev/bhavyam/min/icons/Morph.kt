package dev.bhavyam.min.icons

import kotlin.math.hypot

/**
 * How one icon's strokes become another's. Every stroke is the same number of points along its
 * length; each finds the stroke of the other icon nearest it, and its points are put in the order
 * that makes them travel least, so shapes turn into each other instead of tumbling. Pure geometry.
 */
object Morph {

    /** Points per stroke. */
    const val POINTS = 40

    /** One stroke: x, y, x, y… evenly along it; [closed] ends where it began, so any point may be its first. */
    class Stroke(val xy: FloatArray, val closed: Boolean) {
        val centreX get() = mean(0)
        val centreY get() = mean(1)

        private fun mean(axis: Int): Float {
            var sum = 0f
            for (i in 0 until POINTS) sum += xy[2 * i + axis]
            return sum / POINTS
        }
    }

    /** One stroke's way: its points go [from] … [to]. */
    class Way(val from: FloatArray, val to: FloatArray)

    /**
     * Pairs the strokes of [a] with those of [b]. Where one has more, the others grow out of the
     * middle of the nearest stroke there is, or shrink into it.
     */
    fun ways(a: List<Stroke>, b: List<Stroke>): List<Way> {
        if (a.isEmpty() || b.isEmpty()) return emptyList()
        val out = ArrayList<Way>(maxOf(a.size, b.size))
        val left = b.toMutableList()
        val alone = ArrayList<Stroke>()
        for (s in a) {
            val near = left.minByOrNull { apart(s, it) }
            if (near == null) {
                alone += s
                continue
            }
            left -= near
            out += Way(s.xy, aligned(s, near))
        }
        for (s in alone) out += Way(s.xy, point(b.minBy { apart(s, it) }))
        for (s in left) out += Way(point(a.minBy { apart(s, it) }), s.xy)
        return out
    }

    private fun apart(a: Stroke, b: Stroke) = hypot(a.centreX - b.centreX, a.centreY - b.centreY)

    private fun point(at: Stroke): FloatArray {
        val x = at.centreX
        val y = at.centreY
        return FloatArray(2 * POINTS) { if (it % 2 == 0) x else y }
    }

    /** [to]'s points in the order that takes [from]'s the least way: forwards or back, and for a loop from any start. */
    internal fun aligned(from: Stroke, to: Stroke): FloatArray {
        var best = Float.MAX_VALUE
        var bestStart = 0
        var bestBack = false
        // A loop's last point is its first again, so it turns through one fewer.
        val turns = if (to.closed) POINTS - 1 else 1
        for (start in 0 until turns) for (back in BOTH) {
            var sum = 0f
            for (i in 0 until POINTS) {
                val j = order(i, start, back, to.closed)
                val dx = from.xy[2 * i] - to.xy[2 * j]
                val dy = from.xy[2 * i + 1] - to.xy[2 * j + 1]
                sum += dx * dx + dy * dy
            }
            if (sum < best) {
                best = sum
                bestStart = start
                bestBack = back
            }
        }
        return FloatArray(2 * POINTS) { to.xy[2 * order(it / 2, bestStart, bestBack, to.closed) + it % 2] }
    }

    private fun order(i: Int, start: Int, back: Boolean, closed: Boolean): Int {
        val k = if (back) POINTS - 1 - i else i
        return if (closed) (k + start) % (POINTS - 1) else k
    }

    private val BOTH = booleanArrayOf(false, true)
}
