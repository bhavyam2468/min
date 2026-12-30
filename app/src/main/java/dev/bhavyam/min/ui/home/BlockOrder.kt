package dev.bhavyam.min.ui.home

import android.content.SharedPreferences

/**
 * Which blocks of home keep their spots when two want the same room: the one put down last comes
 * first, and the others step aside for it. Their own spots are never changed by that, so once it
 * moves away they are back on them. Regular home and Music Mode each have their own.
 */
class BlockOrder internal constructor(initial: State, private val write: (State) -> Unit) {

    constructor(prefs: SharedPreferences) : this(
        State(decode(prefs.getString(KEY_HOME, null)), decode(prefs.getString(KEY_MUSIC, null))),
        { prefs.edit().putString(KEY_HOME, it.home.joinToString(",")).putString(KEY_MUSIC, it.music.joinToString(",")).apply() },
    )

    /** The blocks that were moved (by [Block.group]), the latest first; the rest follow in home's own order. */
    data class State(val home: List<Int> = emptyList(), val music: List<Int> = emptyList()) {
        fun of(inMusic: Boolean) = if (inMusic) music else home
    }

    var state = initial
        private set

    /** [block] was just put down. */
    fun first(block: Block, inMusic: Boolean) {
        val next = listOf(block.group) + (state.of(inMusic) - block.group)
        restore(if (inMusic) state.copy(music = next) else state.copy(home = next))
    }

    /** No block goes before another any more. */
    fun clear(inMusic: Boolean) = restore(if (inMusic) state.copy(music = emptyList()) else state.copy(home = emptyList()))

    fun restore(next: State) {
        if (next == state) return
        state = next
        write(next)
    }

    /** Fills [into] with the indices of [blocks] in the order they take their spots, [moved] before all. */
    fun arrange(blocks: List<Block>, moved: Block?, inMusic: Boolean, into: IntArray) {
        var n = 0
        val m = blocks.indexOf(moved)
        if (m >= 0) into[n++] = m
        val latest = state.of(inMusic)
        for (k in latest.indices) {
            val i = blocks.indexOfFirst { it.group == latest[k] }
            if (i >= 0 && i != m) into[n++] = i
        }
        for (i in blocks.indices) if (i != m && blocks[i].group !in latest) into[n++] = i
    }

    private companion object {
        const val KEY_HOME = "block_order"
        const val KEY_MUSIC = "block_order_music"

        fun decode(raw: String?) = raw.orEmpty().split(',').mapNotNull(String::toIntOrNull).distinct()
    }
}
