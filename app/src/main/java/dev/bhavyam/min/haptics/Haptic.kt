package dev.bhavyam.min.haptics

import android.view.View
import dev.bhavyam.min.MinApp

/**
 * What a finger can feel in min. Each of these is felt the same way wherever it happens, in the
 * profile the user chose; no view picks a vibration of its own.
 */
enum class Haptic {
    /** One step along something: a grid dot, a step of a level, the next line of a menu under a sliding finger. */
    Step,

    /** A home going past on the first wheel: a [Step] with a little more to it. */
    Notch,

    /** A pull went past the point where letting go does something; and back before it. */
    Arm,
    Disarm,

    /** Something was done: a result run, a button pressed, a task ticked. */
    Do,

    /** A switch went on, or off. */
    On,
    Off,

    /** Something was picked up to be carried; it landed where it was put. */
    Lift,
    Land,

    /** Something came up over home (search, the widgets page, a menu); it went away again. */
    Open,
    Close,

    /** It goes no further: a level at its end, a page pulled past its last row. */
    End,

    /** It can't be done. */
    No,

    /** Home arrives from the lock screen. */
    Arrive,
}

/** Lets the finger on this view feel [haptic]; [strength] (0 … 1) makes it lighter, for steps that come fast or a level that is low. */
fun View.feel(haptic: Haptic, strength: Float = 1f) = MinApp.of(context).haptics.play(haptic, strength)
