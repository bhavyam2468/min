package dev.bhavyam.min.clock

/** Numbers of a clock in words: "five", "twenty-three". */
object ClockWords {

    private val SMALL = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val TENS = listOf("twenty", "thirty", "forty", "fifty")
    private const val FULL_HOUR = "o’clock"

    /** [n] (0 to 59) in words, two of them joined by a hyphen. */
    fun of(n: Int): String {
        if (n < SMALL.size) return SMALL[n]
        val tens = TENS[n / 10 - 2]
        return if (n % 10 == 0) tens else "$tens-${SMALL[n % 10]}"
    }

    /** The minutes in words: on the hour they say so. */
    fun minutes(n: Int) = if (n == 0) FULL_HOUR else of(n)
}
