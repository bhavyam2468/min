package dev.bhavyam.min.modules.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The music card's pieces, at a phone's real sizes (px at 450 dpi). */
class MusicLayoutTest {

    private val layout = MusicLayout()
    private val dp = 450f / 160f
    private val m = Metrics(
        pad = 14 * dp, button = 40 * dp, title = 20 * dp, small = 17 * dp, progress = 20 * dp,
        leastCover = 40 * dp, leastText = 72 * dp,
    )

    private fun wide(cells: Int) = (cells * 75f + (cells - 1) * 12f) * dp
    private fun tall(cells: Int) = (cells * 84f + (cells - 1) * 12f) * dp
    private fun has(set: Int, p: Piece) = set and p.bit != 0

    @Test fun everySizeStaysInsideAndNothingOverlaps() {
        for (face in Face.entries) for (w in 2..8) for (h in 1..6) {
            val set = layout.fit(face, Piece.ALL, wide(w), tall(h), m)
            val shown = Piece.entries.filter { has(set, it) }
            assertTrue("$face ${w}x$h shows nothing", shown.isNotEmpty())
            for (p in shown) {
                val i = p.ordinal
                val where = "$face ${w}x$h $p ${layout.left[i]},${layout.top[i]} ${layout.right[i]},${layout.bottom[i]}"
                assertTrue(where, layout.top[i] >= -1f && layout.bottom[i] <= tall(h) + 1f && layout.right[i] <= wide(w) + 1f)
                assertTrue(where, layout.right[i] > layout.left[i] && layout.bottom[i] > layout.top[i])
                for (q in shown) {
                    if (p.ordinal >= q.ordinal || (face == Face.Full && (p == Piece.Cover || q == Piece.Cover))) continue
                    val j = q.ordinal
                    val apart = layout.right[i] <= layout.left[j] + 1f || layout.right[j] <= layout.left[i] + 1f ||
                        layout.bottom[i] <= layout.top[j] + 1f || layout.bottom[j] <= layout.top[i] + 1f
                    assertTrue("$where overlaps $q", apart)
                }
            }
        }
    }

    @Test fun aCardOfFourByTwoShowsTheSongAndEveryControl() {
        val set = layout.fit(Face.Side, Piece.ALL, wide(4), tall(2), m)
        for (p in listOf(Piece.Play, Piece.Title, Piece.Cover, Piece.Artist, Piece.Next, Piece.Previous, Piece.Progress)) assertTrue("no $p", has(set, p))
    }

    @Test fun aSmallCardKeepsPlayAndDropsTheLeastFirst() {
        val small = layout.fit(Face.Side, Piece.ALL, wide(2), tall(1), m)
        assertTrue(has(small, Piece.Play))
        for (p in listOf(Piece.Times, Piece.App)) assertTrue("$p on a 2x1", !has(small, p))
    }

    @Test fun aSquareCardWithNoRoomForTheCoverStillShowsTheRest() {
        val set = layout.fit(Face.Side, Piece.ALL, wide(2), tall(2), m)
        assertTrue(!has(set, Piece.Cover))
        for (p in listOf(Piece.Play, Piece.Title, Piece.Artist, Piece.Next, Piece.Progress)) assertTrue("no $p", has(set, p))
    }

    @Test fun whatIsTurnedOffStaysOff() {
        val wanted = Piece.ALL and Piece.Artist.bit.inv()
        assertEquals(0, layout.fit(Face.Side, wanted, wide(8), tall(6), m) and Piece.Artist.bit)
    }

    @Test fun wordsAloneHaveNoCover() {
        assertEquals(0, layout.fit(Face.Type, Piece.ALL, wide(4), tall(2), m) and Piece.Cover.bit)
    }
}
