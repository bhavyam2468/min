package dev.bhavyam.min.music

/** One timed line of lyrics at [timeMs] from the start of the song. */
data class LyricLine(val timeMs: Long, val text: String)

/** Current lyrics for the playing song. */
sealed interface LyricsState {
    data object None : LyricsState
    data object Loading : LyricsState
    data class Synced(val lines: List<LyricLine>) : LyricsState
    data class Plain(val lines: List<String>) : LyricsState
}

/**
 * Live lyrics for [NowPlaying.song], registered by a lyrics module. Listeners hear on the main
 * thread. [indexAt] must not allocate (called during draw and spring frames).
 */
interface LyricsSource {
    val state: LyricsState
    fun addListener(listener: () -> Unit)
    fun removeListener(listener: () -> Unit)

    /** Index of the active line at [positionMs] in [LyricsState.Synced.lines], or -1 before the first line / when not synced. */
    fun indexAt(positionMs: Long): Int
}
