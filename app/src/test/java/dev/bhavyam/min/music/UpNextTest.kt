package dev.bhavyam.min.music

import org.junit.Assert.assertEquals
import org.junit.Test

class UpNextTest {
    private val ids = listOf(10L, 11L, 12L, 13L)

    @Test fun `starts after the song that is on`() = assertEquals(2..3, UpNext.range(ids, 11L, 6))

    @Test fun `no more than asked for`() = assertEquals(1..2, UpNext.range(ids, 10L, 2))

    @Test fun `nothing after the last`() = assertEquals(true, UpNext.range(ids, 13L, 6).isEmpty())

    @Test fun `all of it when the player doesn't say where it is`() = assertEquals(0..3, UpNext.range(ids, -1L, 6))
}
