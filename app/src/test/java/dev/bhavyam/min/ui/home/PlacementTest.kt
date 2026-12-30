package dev.bhavyam.min.ui.home

import dev.bhavyam.min.theme.Anchor
import dev.bhavyam.min.ui.home.Placement.Box
import dev.bhavyam.min.ui.home.Placement.Out
import dev.bhavyam.min.ui.home.Placement.Req
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacementTest {

    private val portrait = Box(0f, 0f, 400f, 800f)
    private val landscape = Box(0f, 0f, 800f, 360f)
    private val gap = 28f

    private fun req(w: Float, h: Float, fx: Float, fy: Float) =
        Req(w, h, 0f, fx, fy, third(fx), third(fy))

    private fun third(f: Float) = if (f <= 0.3f) 0f else if (f >= 0.7f) 1f else 0.5f

    private fun resolve(box: Box, vararg reqs: Req): Array<Out> {
        val outs = Array(reqs.size) { Out() }
        Placement.resolve(box, gap, arrayOf(*reqs), outs)
        return outs
    }

    private fun touches(a: Box, b: Box) =
        a.left < b.right + gap && b.left < a.right + gap && a.top < b.bottom + gap && b.top < a.bottom + gap

    private fun inside(box: Box, r: Box) =
        r.left >= box.left - 0.01f && r.top >= box.top - 0.01f && r.right <= box.right + 0.01f && r.bottom <= box.bottom + 0.01f

    @Test fun anchorPointsDoNotDependOnBlockSize() {
        for (size in listOf(50f, 120f, 300f)) {
            val out = resolve(portrait, req(size, size / 2, 0f, 0f))[0]
            assertEquals(0f, out.rect.left)
            assertEquals(0f, out.rect.top)
            val end = resolve(portrait, req(size, size / 2, 1f, 1f))[0]
            assertEquals(400f, end.rect.right)
            assertEquals(800f, end.rect.bottom)
            val mid = resolve(portrait, req(size, size / 2, 0.5f, 0.5f))[0]
            assertEquals(200f, mid.rect.centerX)
            assertEquals(400f, mid.rect.centerY)
        }
    }

    @Test fun aBlocksCentreSitsOnItsPoint() {
        val out = resolve(portrait, req(80f, 40f, 0.25f, 0.25f))[0]
        assertEquals(100f, out.rect.centerX)
        assertEquals(200f, out.rect.centerY)
    }

    @Test fun nearAnEdgeTheBlockIsHeldInside() {
        val out = resolve(portrait, req(300f, 100f, 0.25f, 0f))[0]
        assertEquals(0f, out.rect.left)
        assertEquals(0f, out.rect.top)
    }

    @Test fun neverOverlapsAndStaysInside() {
        val spots = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        for (box in listOf(portrait, landscape)) for (ax in spots) for (ay in spots) for (bx in spots) for (by in spots) {
            val outs = resolve(box, req(260f, 140f, ax, ay), req(180f, 300f, bx, by))
            assertFalse("overlap at $ax,$ay / $bx,$by", touches(outs[0].rect, outs[1].rect) && outs[1].fit > Placement.MIN_FIT)
            for (o in outs) assertTrue("outside at $ax,$ay / $bx,$by", inside(box, o.rect))
        }
    }

    @Test fun laterBlockYieldsByMovingThenShrinking() {
        val outs = resolve(landscape, req(300f, 200f, 0f, 0f), req(300f, 200f, 0f, 1f))
        assertEquals(1f, outs[0].fit)
        assertTrue(outs[1].fit < 1f)
        assertFalse(touches(outs[0].rect, outs[1].rect))
    }

    @Test fun aBlockWithNoRoomToBePushedTakesTheNearestFreeDot() {
        val outs = Array(2) { Out() }
        // Two tall blocks can't stand above each other here, but they can side by side.
        Placement.resolve(landscape, gap, arrayOf(req(200f, 300f, 0f, 0f), req(200f, 300f, 0f, 1f)), outs, across = 5, down = 3)
        assertEquals(1f, outs[1].fit)
        assertTrue(outs[1].rect.left > outs[0].rect.right)
        assertFalse(touches(outs[0].rect, outs[1].rect))
    }

    @Test fun aBlockPushedAsideIsBackOnItsSpotOnceTheOtherLeaves() {
        val still = req(200f, 100f, 0f, 0.5f)
        val before = resolve(portrait, still)[0].rect.top
        assertTrue(resolve(portrait, req(200f, 100f, 0f, 0.5f), still)[1].rect.top != before)
        assertEquals(before, resolve(portrait, req(200f, 100f, 0f, 0f), still)[1].rect.top)
    }

    @Test fun theBlockPutDownLastGoesFirst() {
        val order = BlockOrder(BlockOrder.State()) {}
        val blocks = listOf(Block.Clock, Block(0), Block(1))
        val turns = IntArray(3)
        order.first(Block(0), inMusic = false)
        order.first(Block(1), inMusic = false)
        order.arrange(blocks, null, false, turns)
        assertEquals(listOf(2, 1, 0), turns.toList())
        order.arrange(blocks, Block.Clock, false, turns)
        assertEquals(listOf(0, 2, 1), turns.toList())
        order.arrange(blocks, null, true, turns)
        assertEquals(listOf(0, 1, 2), turns.toList())
    }

    @Test fun oversizedBlockIsFittedIntoTheBox() {
        val out = resolve(landscape, req(200f, 600f, 0f, 0f))[0]
        assertEquals(0.6f, out.fit, 0.001f)
        assertTrue(inside(landscape, out.rect))
    }

    @Test fun freeMeansNoPushAndNoShrink() {
        val placed = resolve(portrait, req(300f, 100f, 0f, 0f))
        assertFalse(Placement.isFree(portrait, gap, req(200f, 100f, 0f, 0f), placed, 1))
        assertFalse(Placement.isFree(portrait, gap, req(200f, 100f, 0.5f, 0f), placed, 1))
        assertTrue(Placement.isFree(portrait, gap, req(200f, 100f, 0f, 1f), placed, 1))
    }

    @Test fun musicModePortraitDefaultsNeverOverlap() {
        val box = Box(0f, 0f, 360f, 760f)
        val clock = MusicAnchors.DEFAULT_CLOCK
        val lyrics = MusicAnchors.DEFAULT_LYRICS
        val player = MusicAnchors.DEFAULT_NOW_PLAYING
        val group = MusicAnchors.DEFAULT_GROUP
        val outs = resolve(
            box,
            req(140f, 64f, clock.fx, clock.fy),
            req(360f, 136f, lyrics.fx, lyrics.fy),
            req(360f, 118f, player.fx, player.fy),
            req(160f, 160f, group.fx, group.fy),
        )
        for (i in outs.indices) {
            assertEquals("block $i fit", 1f, outs[i].fit, 0.001f)
            assertTrue("block $i inside", inside(box, outs[i].rect))
            for (j in i + 1 until outs.size) {
                assertFalse("blocks $i and $j overlap", touches(outs[i].rect, outs[j].rect))
            }
        }
    }

    @Test fun musicModeLandscapeDefaultsNeverOverlap() {
        val box = Box(0f, 0f, 800f, 360f)
        val clock = MusicAnchors.DEFAULT_CLOCK_WIDE
        val lyrics = MusicAnchors.DEFAULT_LYRICS_WIDE
        val player = MusicAnchors.DEFAULT_NOW_PLAYING_WIDE
        val group = MusicAnchors.DEFAULT_GROUP_WIDE
        val outs = resolve(
            box,
            req(140f, 64f, clock.fx, clock.fy),
            req(340f, 136f, lyrics.fx, lyrics.fy),
            req(340f, 118f, player.fx, player.fy),
            req(160f, 150f, group.fx, group.fy),
        )
        for (i in outs.indices) {
            assertEquals("wide block $i fit", 1f, outs[i].fit, 0.001f)
            assertTrue("wide block $i inside", inside(box, outs[i].rect))
            for (j in i + 1 until outs.size) {
                assertFalse("wide blocks $i and $j overlap", touches(outs[i].rect, outs[j].rect))
            }
        }
    }

    @Test fun collapsedLyricsLeavesOtherMusicBlocksUntouched() {
        val box = Box(0f, 0f, 360f, 760f)
        val clock = MusicAnchors.DEFAULT_CLOCK
        val lyrics = MusicAnchors.DEFAULT_LYRICS
        val player = MusicAnchors.DEFAULT_NOW_PLAYING
        val outs = resolve(
            box,
            req(140f, 64f, clock.fx, clock.fy),
            req(0f, 0f, lyrics.fx, lyrics.fy),
            req(360f, 120f, player.fx, player.fy),
        )
        assertEquals(1f, outs[2].fit, 0.001f)
        assertTrue(outs[1].rect.isEmpty)
        assertFalse(touches(outs[0].rect, outs[2].rect))
    }

    @Test fun musicAnchorsKeepPortraitLandscapeAndBlocksSeparate() {
        var saved: MusicAnchors.State? = null
        val anchors = MusicAnchors(MusicAnchors.State()) { saved = it }
        val customPlayer = Anchor(0.5f, 0.5f)
        val customWideLyrics = Anchor(0.75f, 0.25f)
        val customGroup = Anchor(1f, 1f)

        anchors.move(Block.NowPlaying, wide = false, anchor = customPlayer)
        anchors.move(Block.Lyrics, wide = true, anchor = customWideLyrics)
        anchors.move(Block(0), wide = false, anchor = customGroup)

        assertEquals(customPlayer, anchors.at(Block.NowPlaying, wide = false))
        assertEquals(MusicAnchors.DEFAULT_NOW_PLAYING_WIDE, anchors.at(Block.NowPlaying, wide = true))
        assertEquals(MusicAnchors.DEFAULT_LYRICS, anchors.at(Block.Lyrics, wide = false))
        assertEquals(customWideLyrics, anchors.at(Block.Lyrics, wide = true))
        assertEquals(customGroup, anchors.at(Block(0), wide = false))
        assertEquals(MusicAnchors.DEFAULT_GROUP_WIDE, anchors.at(Block(0), wide = true))
        assertEquals(anchors.state, saved)

        val snap = anchors.state
        anchors.reset()
        assertEquals(MusicAnchors.DEFAULT_NOW_PLAYING, anchors.at(Block.NowPlaying, wide = false))
        anchors.restore(snap)
        assertEquals(customPlayer, anchors.at(Block.NowPlaying, wide = false))
    }

    @Test
    fun theDockIsASpotOfItsOwnAndTheBottomRowIsNot() {
        assertEquals(Anchor.Dock, Anchor.decode(Anchor.Dock.encode()))
        assertEquals(false, Anchor(0.5f, 1f).isDock)
        assertEquals(Anchor(0.5f, 1f), Anchor.decode(Anchor(0.5f, 1f).encode()))
    }
}
