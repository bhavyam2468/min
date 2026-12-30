package dev.bhavyam.min.theme

/**
 * The looks an app row on home can take. [Plain] and [Muted] are just the name; the others put a
 * button behind it, in the colours of [ButtonColours]. [id] is how a look is kept, whatever is added
 * or taken out here.
 */
enum class ButtonVariant(val id: Int) {
    Plain(0),
    Solid(1),
    Soft(2),
    Outline(3),
    Ghost(4),
    /** Just the name, in the quiet colour — the apps' match for a muted clock. */
    Muted(6),
    ;

    /** Whether the text stands on a colour of the button's own. */
    val isFilled get() = this == Solid || this == Soft

    /** Whether anything is drawn behind the text at rest. */
    val hasShape get() = isFilled || this == Outline

    companion object {
        /** The place in [entries] of the look kept as [id]; one there is no more of (a gradient, 5) comes back as the boldest. */
        fun placeOf(id: Int) = (entries.firstOrNull { it.id == id } ?: Solid).ordinal
    }
}
