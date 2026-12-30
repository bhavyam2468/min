package dev.bhavyam.min.theme

/** A colour as the eye takes it: how light, and how vivid (OKLCH chroma), at the home's hue. */
data class Shade(val light: Float, val chroma: Float)

/**
 * What the buttons behind home's names are painted, for a home whose background is [ground] light. They
 * are for homes that want to be loud, so they are never a wash: always near the most vivid their hue can
 * be, and always well apart from what they stand on. Only a home in black and white has them in black
 * and white. Pure.
 */
class ButtonColours private constructor(val solid: Shade, val soft: Shade, val line: Shade, private val hue: Float) {

    /** What is written on [fill]. */
    fun on(fill: Shade) = if (fill.light >= DARK_TEXT_FROM) shade(0.2f, hue, INK) else shade(0.98f, hue, INK)

    companion object {
        /** A home with less colour than this has none. */
        private const val COLOURLESS = 0.04f

        /** The least of its hue's most vivid a button takes, however quiet the home. */
        private const val LOUD = 0.85f

        /** A light ground above this is a paper; under it, a colour itself. */
        private const val PAPER = 0.88f
        private const val DARK_TEXT_FROM = 0.62f
        private const val INK = 0.5f

        /** Where [hue] is at its most vivid, of what stands out on paper: blue glows dark, yellow only light (darker, it is brown). */
        private fun glow(hue: Float) = GLOWS.maxBy { Oklch.most(it, hue) }
        private val GLOWS = listOf(0.55f, 0.6f, 0.65f, 0.7f, 0.74f)

        private fun shade(light: Float, hue: Float, share: Float) = Shade(light, Oklch.most(light, hue) * share)

        /** [vivid]: how colourful the home is, 0 … 1 (its background or its apps, whichever is more). */
        fun of(ground: Float, dark: Boolean, hue: Float, vivid: Float): ButtonColours {
            val grey = vivid < COLOURLESS
            val v = if (grey) 0f else maxOf(vivid, LOUD)
            fun s(light: Float, share: Float = v) = shade(light, hue, minOf(share, v))
            return when {
                dark && grey -> ButtonColours(s(0.96f), s(ground + 0.26f), s(0.9f), hue)
                grey -> ButtonColours(s(0.16f), s(ground - 0.16f), s(0.3f), hue)
                // bright on the dark
                dark -> ButtonColours(s(maxOf(0.78f, ground + 0.26f)), s(maxOf(0.42f, ground + 0.14f)), s(maxOf(0.8f, ground + 0.26f)), hue)
                // the full colour, and a strong tint of it, on paper
                ground >= PAPER -> ButtonColours(s(glow(hue)), s(0.82f), s(0.55f), hue)
                // on a colour: its palest, nearly white, and its deepest
                else -> ButtonColours(s(0.965f, 0.7f), s(ground - 0.24f), s(ground - 0.34f), hue)
            }
        }
    }
}
