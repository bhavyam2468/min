package dev.bhavyam.min.music

/** A song waiting to be played, and the way to go to it now. */
class UpNext(val title: String, val artist: String, val play: () -> Unit) {

    companion object {
        /** Which of a queue's [ids] come after the one that is on ([active]; all of them when it isn't there), [most] at most. */
        fun range(ids: List<Long>, active: Long, most: Int): IntRange {
            val from = ids.indexOf(active) + 1
            return from until minOf(ids.size, from + most)
        }
    }
}
