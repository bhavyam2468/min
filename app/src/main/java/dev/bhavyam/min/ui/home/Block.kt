package dev.bhavyam.min.ui.home

/**
 * Something on home that is placed on the grid, resized and moved: the clock, the Music Mode
 * now-playing or lyrics blocks, or one of home's groups (by its index).
 */
data class Block(val group: Int) {
    val isClock get() = group == CLOCK
    val isNowPlaying get() = group == NOW_PLAYING
    val isLyrics get() = group == LYRICS
    val isGroup get() = group >= 0

    companion object {
        private const val CLOCK = -1
        private const val NOW_PLAYING = -2
        private const val LYRICS = -3

        val Clock = Block(CLOCK)
        val NowPlaying = Block(NOW_PLAYING)
        val Lyrics = Block(LYRICS)
    }
}
