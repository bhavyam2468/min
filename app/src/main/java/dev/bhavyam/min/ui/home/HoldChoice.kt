package dev.bhavyam.min.ui.home

import kotlin.math.abs

/**
 * What letting go of a held player does, by how far (dp) the finger has slid from where it went down:
 * its own spot does what the hint shows, up does the extra one above it (when there is one). Off to a
 * side, down, or on past the extra one, is nothing: the way out.
 */
enum class HoldChoice {
    None, Main, Extra;

    companion object {
        fun at(dx: Float, dy: Float, hasExtra: Boolean): HoldChoice = when {
            abs(dx) > SIDE -> None
            abs(dy) <= NEAR -> Main
            dy < 0f && hasExtra -> if (-dy <= FAR) Extra else None
            else -> if (abs(dy) <= SIDE) Main else None
        }

        private const val NEAR = 28f
        private const val SIDE = 40f
        private const val FAR = 130f
    }
}
