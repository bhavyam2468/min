package dev.bhavyam.min.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HoldChoiceTest {
    private fun at(dx: Float, dy: Float, extra: Boolean = true) = HoldChoice.at(dx, dy, extra)

    @Test fun `a finger that stays, or trembles, does what the hint shows`() {
        assertEquals(HoldChoice.Main, at(0f, 0f))
        assertEquals(HoldChoice.Main, at(12f, -20f))
    }

    @Test fun `up is the extra one`() = assertEquals(HoldChoice.Extra, at(0f, -60f))

    @Test fun `off to a side, down or past the extra one takes it back`() {
        assertEquals(HoldChoice.None, at(60f, 0f))
        assertEquals(HoldChoice.None, at(-60f, -60f))
        assertEquals(HoldChoice.None, at(0f, 60f))
        assertEquals(HoldChoice.None, at(0f, -200f))
    }

    @Test fun `what can't be done is not there`() = assertEquals(HoldChoice.None, at(0f, -60f, extra = false))
}
