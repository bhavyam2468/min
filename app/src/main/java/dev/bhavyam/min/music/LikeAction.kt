package dev.bhavyam.min.music

/**
 * Reads what a player's own extra button does from its id and name. There is no standard "like" on
 * Android: each player publishes a button of its own, and names it as it pleases.
 */
object LikeAction {

    /** What a player's button is to the song: pressing it likes it, takes the like back, or neither. */
    enum class Kind { Like, Unlike, Other }

    fun kindOf(action: String, name: String): Kind {
        val text = "$action $name".lowercase().replace('_', ' ')
        return when {
            AGAINST.containsMatchIn(text) || !ABOUT.containsMatchIn(text) -> Kind.Other
            BACK.containsMatchIn(text) -> Kind.Unlike
            else -> Kind.Like
        }
    }

    private val ABOUT = Regex("like|heart|favou?rite|collection|library|liked songs|thumbs? ?up")
    private val AGAINST = Regex("dislike|thumbs? ?down")
    private val BACK = Regex("remove|unlike|unheart|unfavou?rite|undo")
}
