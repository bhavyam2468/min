package dev.bhavyam.min.modules.notifications

import kotlin.math.max
import kotlin.math.min

/** The music widget's pieces, from the one a small card keeps longest to the first it drops. [key] is how it is saved. */
internal enum class Piece(val key: String) {
    Play("play"), Title("title"), Cover("cover"), Artist("artist"), Next("next"),
    Progress("progress"), Previous("previous"), App("app"), Times("times");

    val bit get() = 1 shl ordinal

    companion object {
        val ALL = entries.fold(0) { set, p -> set or p.bit }
    }
}

/** How the pieces stand: the cover [Side] by side with the words, the cover [Full] behind them, or the words alone, large ([Type]). */
internal enum class Face { Side, Full, Type }

/** The sizes (px) the layout is made of. */
internal class Metrics(
    val pad: Float, val button: Float, val title: Float, val small: Float, val progress: Float,
    val leastCover: Float, val leastText: Float,
)

/**
 * Where each [Piece] goes on a card. The most important come first and each stays only if there is
 * room for it, so every size looks meant. Plain Kotlin, unit-tested; nothing is allocated.
 */
internal class MusicLayout {

    val left = FloatArray(Piece.entries.size)
    val top = FloatArray(Piece.entries.size)
    val right = FloatArray(Piece.entries.size)
    val bottom = FloatArray(Piece.entries.size)

    /** Places as many of [wanted] (bits) as fit a card [w] × [h], and returns which those are. */
    fun fit(face: Face, wanted: Int, w: Float, h: Float, m: Metrics): Int {
        val can = if (face == Face.Type) wanted and Piece.Cover.bit.inv() else wanted
        var set = 0
        for (i in Piece.entries.indices) {
            val more = set or (can and (1 shl i))
            if (more != set && place(face, more, w, h, m)) set = more
        }
        place(face, set, w, h, m)
        return set
    }

    /** Places every one of [set], cover and all, in a corner where [Face.Full] would hide it: for turning pieces on and off. */
    fun lay(face: Face, set: Int, w: Float, h: Float, m: Metrics): Boolean = place(if (face == Face.Full) Face.Side else face, set, w, h, m)

    private fun put(p: Piece, l: Float, t: Float, r: Float, b: Float) {
        left[p.ordinal] = l
        top[p.ordinal] = t
        right[p.ordinal] = r
        bottom[p.ordinal] = b
    }

    private fun place(face: Face, set: Int, w: Float, h: Float, m: Metrics): Boolean {
        fun has(p: Piece) = set and p.bit != 0
        val pad = min(m.pad, h * PAD_SHARE)
        val room = h - 2 * pad
        var fits = true
        var start = pad
        val end = w - pad

        if (has(Piece.Cover)) {
            if (face == Face.Full) put(Piece.Cover, 0f, 0f, w, h) else {
                val side = min(room, w * COVER_SHARE)
                put(Piece.Cover, pad, (h - side) / 2f, pad + side, (h + side) / 2f)
                start = pad + side + pad
                fits = side >= m.leastCover
            }
        }

        val title = if (has(Piece.Title)) m.title else 0f
        val artist = if (has(Piece.Artist)) m.small else 0f
        val app = if (has(Piece.App)) m.small else 0f
        val progress = if (has(Piece.Progress)) m.progress else 0f
        val times = if (has(Piece.Times)) m.small else 0f
        val buttons = CONTROLS.count(::has)
        val across = buttons * m.button
        val button = if (buttons > 0) m.button else 0f
        val words = app + title + artist

        // Low cards have the controls beside the words, taller ones under them.
        val stacked = words + progress + times + button <= room
        val wordsEnd = if (stacked || buttons == 0) end else end - across
        val upper = if (stacked) words else max(words, button)
        val used = upper + progress + times + if (stacked) button else 0f
        fits = fits && used <= room + ROUNDING && end - start >= across
        if (words > 0f) fits = fits && wordsEnd - start >= m.leastText
        if (progress + times > 0f) fits = fits && end - start >= m.leastText

        var y = if (face == Face.Full) h - pad - used else (h - used) / 2f
        var line = y + (upper - words) / 2f
        put(Piece.App, start, line, wordsEnd, line + app)
        line += app
        put(Piece.Title, start, line, wordsEnd, line + title)
        line += title
        put(Piece.Artist, start, line, wordsEnd, line + artist)

        val beside = y + (upper - button) / 2f
        y += upper
        put(Piece.Progress, start, y, end, y + progress)
        y += progress
        put(Piece.Times, start, y, end, y + times)
        y += times

        // Under the words the controls line up with them; a glyph's box is wider than the glyph, so it steps out by the difference.
        var x = if (stacked) start - (m.button - m.title) / 2f else end - across
        val row = if (stacked) y else beside
        for (p in CONTROLS) {
            val wide = if (has(p)) m.button else 0f
            put(p, x, row, x + wide, row + button)
            x += wide
        }
        return fits
    }

    private companion object {
        val CONTROLS = arrayOf(Piece.Previous, Piece.Play, Piece.Next)

        /** A card's padding is at most this share of its height, and a cover beside the words at most this share of its width. */
        const val PAD_SHARE = 0.14f
        const val COVER_SHARE = 0.45f
        const val ROUNDING = 0.5f
    }
}
