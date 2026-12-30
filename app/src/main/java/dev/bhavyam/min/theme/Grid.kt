package dev.bhavyam.min.theme

/**
 * Home's placement grid: [across] dots by [down], each set on its own. Both are odd, so there is
 * always a middle line. The grid tool steps through [PRESETS]; a glide while its dots show sets
 * either count by hand ([stepped]).
 */
data class Grid(val across: Int, val down: Int) {

    val label get() = "$across × $down"

    /** The preset after this one, back to the first after the last; from a grid set by hand, the first. */
    val next get() = PRESETS[(PRESETS.indexOf(this) + 1) % PRESETS.size]

    /** On its side: for a screen wider than tall, whose many dots go along its long side. */
    val turned get() = Grid(down, across)

    /** The point at column [i], row [j]. */
    fun at(i: Int, j: Int) = Anchor(i / (across - 1f), j / (down - 1f))

    /** [x] and [y] steps more dots (fewer when negative) across and down, two to a step so the middle line stays. */
    fun stepped(x: Int, y: Int) = Grid(
        (across + x * PAIR).coerceIn(FEWEST, MOST_ACROSS),
        (down + y * PAIR).coerceIn(FEWEST, MOST_DOWN),
    )

    companion object {
        const val FEWEST = 3
        const val MOST_ACROSS = 9
        const val MOST_DOWN = 21
        private const val PAIR = 2

        val PRESETS = listOf(Grid(3, 3), Grid(3, 5), Grid(5, 5), Grid(5, 9), Grid(7, 13))
        val DEFAULT = Grid(5, 9)

        /** The most dots any grid has, either way up. */
        const val MOST = MOST_ACROSS * MOST_DOWN

        /** A saved grid, or null if it isn't one min makes (even, or out of range). */
        fun of(across: Int, down: Int) = Grid(across, down).takeIf {
            across % PAIR == 1 && down % PAIR == 1 && across in FEWEST..MOST_ACROSS && down in FEWEST..MOST_DOWN
        }
    }
}
