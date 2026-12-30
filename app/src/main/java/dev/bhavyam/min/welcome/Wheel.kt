package dev.bhavyam.min.welcome

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Cards standing on the rim of a big wheel whose middle is far below the screen: the one at the top is
 * upright, those beside it lean outwards and sit a little lower. There is no first or last. Pushed hard
 * it spins like a dial, and where it stops is chance. Pure.
 */
object Wheel {
    /** Degrees between two cards. */
    const val STEP = 9f

    /** A flick carries on this long (s) at the speed it had, and past this many cards at most. */
    private const val CARRY = 0.12f
    private const val FARTHEST = 2

    /** How far card [i] of [n] is from the top when the wheel stands at [at], the short way round. */
    fun offset(i: Int, at: Float, n: Int): Float {
        val d = i - at
        return d - n * floor(d / n + HALF)
    }

    /** Thrown faster than this (cards a second) it spins. */
    private const val SPINS_FROM = 5f

    /** A spin starts this much faster than the finger, up to a most, and goes on for as many cards as it would in a [LONGEST]th to a [SHORTEST]th of a second at that speed. */
    private const val KICK = 1.8f
    private const val FASTEST = 26f
    private const val SHORTEST = 3f
    private const val LONGEST = 1.7f

    /**
     * A spin: from [speed] (cards a second, either way) it slows down evenly, as friction does, and stops at
     * [to]. [slowing] is the stiffness of the spring, without bounce, that does just that.
     */
    class Spin(val to: Float, val speed: Float, val slowing: Float)

    /** The spin a throw at [thrown] gives a wheel standing at [at], [chance] (0 … 1) deciding how long it lasts; null when it was no more than a flick. */
    fun spin(at: Float, thrown: Float, chance: Float): Spin? {
        if (abs(thrown) < SPINS_FROM) return null
        val speed = (thrown * KICK).coerceIn(-FASTEST, FASTEST)
        val to = (at + speed / (SHORTEST + (LONGEST - SHORTEST) * chance)).roundToInt().toFloat()
        val rate = speed / (to - at)
        return Spin(to, speed, rate * rate)
    }

    /** Which card is at the top. */
    fun top(at: Float, n: Int) = Math.floorMod(at.roundToInt(), n)

    /** Where it comes to rest, let go at [at] moving [speed] cards a second, having been taken hold of at [from]. */
    fun rest(at: Float, speed: Float, from: Float): Float {
        val near = from.roundToInt()
        return (at + speed * CARRY).roundToInt().coerceIn(near - FARTHEST, near + FARTHEST).toFloat()
    }

    /** Across and down (as shares of the wheel's radius) from the top, for a card [offset] cards from it. */
    fun x(offset: Float) = sin(angle(offset))
    fun y(offset: Float) = 1f - cos(angle(offset))

    private fun angle(offset: Float) = Math.toRadians((offset * STEP).toDouble()).toFloat()

    private const val HALF = 0.5f
}
