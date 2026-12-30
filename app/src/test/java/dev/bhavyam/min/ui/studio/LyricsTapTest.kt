package dev.bhavyam.min.ui.studio

import dev.bhavyam.min.Globals
import dev.bhavyam.min.clock.Tone
import dev.bhavyam.min.ui.home.Block
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTapTest {

    private val start = Globals.DEFAULT_TOKENS

    private fun tapped(docked: Boolean) = Zone.of(Block.Lyrics, Part.Body, docked = docked).let { it.tap(start, Hit(it, Block.Lyrics))!! }

    @Test fun `in the dock a tap changes only the background`() {
        val next = tapped(docked = true)
        assertEquals(start.copy(lyricsStyle = next.lyricsStyle), next)
        assert(next.lyricsStyle != start.lyricsStyle)
    }

    @Test fun `out of the dock taps go through every colour and back`() {
        val zone = Zone.of(Block.Lyrics, Part.Body)
        val seen = generateSequence(start) { zone.tap(it, Hit(zone, Block.Lyrics)) }.take(4).map { it.lyricsTone }.toList()
        assertEquals(listOf(Tone.Text, Tone.Muted, Tone.Accent, Tone.Text), seen)
        assertEquals(start.lyricsStyle, tapped(docked = false).lyricsStyle)
    }
}
