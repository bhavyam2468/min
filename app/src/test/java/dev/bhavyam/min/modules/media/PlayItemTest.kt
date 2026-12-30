package dev.bhavyam.min.modules.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayItemTest {

    @Test
    fun whatFollowsPlay() {
        assertEquals("despacito", PlayItem.subjectOf("play despacito"))
        assertEquals("Daft Punk", PlayItem.subjectOf("Play Daft Punk"))
        assertEquals("ab", PlayItem.subjectOf("play ab"))
    }

    @Test
    fun onlyAtTheStartWithSomethingToPlay() {
        for (q in listOf("play", "play ", "play a", "play  x", "replay despacito", "playlist rock", "let's play chess", "player")) assertNull(q, PlayItem.subjectOf(q))
    }
}
