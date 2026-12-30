package dev.bhavyam.min.clock

/** How far apart two lines of the clock stand, and what is big enough on it to run together. Pure. */
object LineGap {

    /** Lines at least this share of the clock's biggest text are big enough for running into each other to look meant. */
    const val BIG = 0.6f

    /** What is kept clear between two lines that may not touch, as a share of the smaller one's text size. */
    private const val CLEAR = 0.16f

    /** Whether two lines may overlap: both tell the time, and both are big. A date run into the numbers only looks broken. */
    fun mayOverlap(aboveIsTime: Boolean, above: Float, belowIsTime: Boolean, below: Float, biggest: Float) =
        aboveIsTime && belowIsTime && minOf(above, below) >= biggest * BIG

    /**
     * From one baseline to the next: what the spacing chosen makes it ([wanted]), but, unless they may
     * [overlap], never so little that the ink of the upper line ([hangs] below its baseline) comes near
     * that of the lower one (standing [stands] over its own), the smaller text being [small].
     */
    fun pitch(wanted: Float, overlap: Boolean, hangs: Float, stands: Float, small: Float) =
        if (overlap) wanted else maxOf(wanted, hangs + stands + small * CLEAR)
}
