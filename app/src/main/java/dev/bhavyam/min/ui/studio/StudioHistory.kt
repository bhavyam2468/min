package dev.bhavyam.min.ui.studio

import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.theme.Tokens
import dev.bhavyam.min.ui.home.BlockOrder
import dev.bhavyam.min.ui.home.MusicAnchors

/** Undo / redo over committed states of home — its look, groups, and Music Mode anchors (Token Studio keeps the last 300). */
class StudioHistory(initial: State) {

    /** One step: the tokens, the groups with their names and spots, Music Mode anchors, and which block goes first, and the photo behind it. */
    data class State(
        val tokens: Tokens,
        val groups: List<HomeGroup>,
        val musicAnchors: MusicAnchors.State? = null,
        val order: BlockOrder.State? = null,
        val photo: String? = null,
    )

    private val states = ArrayList<State>().apply { add(initial) }
    private var index = 0

    val canUndo get() = index > 0
    val canRedo get() = index < states.lastIndex

    /** The state undo and redo are at. */
    val current get() = states[index]

    /** Record [state] as the newest; a no-op if nothing changed. */
    fun commit(state: State): Boolean {
        if (state == states[index]) return false
        while (states.lastIndex > index) states.removeAt(states.lastIndex)
        states += state
        if (states.size > LIMIT) states.removeAt(0)
        index = states.lastIndex
        return true
    }

    fun undo(): State? = if (canUndo) states[--index] else null

    fun redo(): State? = if (canRedo) states[++index] else null

    private companion object {
        const val LIMIT = 300
    }
}
