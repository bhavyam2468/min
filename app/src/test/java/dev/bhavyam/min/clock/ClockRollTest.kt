package dev.bhavyam.min.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockRollTest {

    @Test fun minuteSingleDigitRollsOnlyChangedChar() {
        val d = ClockRoll.diff("25", "26")
        assertTrue(d.hasChange)
        assertEquals(1, d.prefix)
        assertEquals(0, d.suffix)
        assertEquals("5", "25".substring(d.oldChangedStart, d.oldChangedEnd))
        assertEquals("6", "26".substring(d.newChangedStart, d.newChangedEnd))
    }

    @Test fun hourAndMinuteRolloverAcrossWidthChanges() {
        val nineToTen = ClockRoll.diff("9", "10")
        assertTrue(nineToTen.hasChange)
        assertEquals(0, nineToTen.prefix)
        assertEquals(0, nineToTen.suffix)
        assertEquals("9", "9".substring(nineToTen.oldChangedStart, nineToTen.oldChangedEnd))
        assertEquals("10", "10".substring(nineToTen.newChangedStart, nineToTen.newChangedEnd))

        val twelveToOne = ClockRoll.diff("12", "1")
        assertTrue(twelveToOne.hasChange)
        assertEquals(1, twelveToOne.prefix)
        assertEquals(0, twelveToOne.suffix)
        assertEquals("2", "12".substring(twelveToOne.oldChangedStart, twelveToOne.oldChangedEnd))
        assertEquals("", "1".substring(twelveToOne.newChangedStart, twelveToOne.newChangedEnd))

        val thirtyOneToOne = ClockRoll.diff("31", "1")
        assertTrue(thirtyOneToOne.hasChange)
        assertEquals(0, thirtyOneToOne.prefix)
        assertEquals(1, thirtyOneToOne.suffix)
        assertEquals("3", "31".substring(thirtyOneToOne.oldChangedStart, thirtyOneToOne.oldChangedEnd))
        assertEquals("", "1".substring(thirtyOneToOne.newChangedStart, thirtyOneToOne.newChangedEnd))
    }

    @Test fun midnightDateAndLiveStatusKeepSharedAffixes() {
        val day = ClockRoll.diff("Monday", "Tuesday")
        assertEquals(0, day.prefix)
        assertEquals(3, day.suffix) // "day"
        assertEquals("Mon", "Monday".substring(day.oldChangedStart, day.oldChangedEnd))
        assertEquals("Tues", "Tuesday".substring(day.newChangedStart, day.newChangedEnd))

        val month = ClockRoll.diff("November", "December")
        assertEquals(0, month.prefix)
        assertEquals(5, month.suffix) // "ember"

        val ampm = ClockRoll.diff("am", "pm")
        assertEquals(0, ampm.prefix)
        assertEquals(1, ampm.suffix) // "m"

        val pct = ClockRoll.diff("53%", "54%")
        assertEquals(1, pct.prefix) // "5"
        assertEquals(1, pct.suffix) // "%"

        val onOff = ClockRoll.diff("On", "Off")
        assertEquals(1, onOff.prefix) // "O"
        assertEquals(0, onOff.suffix)

        val tasks = ClockRoll.diff("3 to do", "2 to do")
        assertEquals(0, tasks.prefix)
        assertEquals(6, tasks.suffix) // " to do"
    }

    @Test fun identicalTextHasNoChange() {
        val same = ClockRoll.diff("25", "25")
        assertFalse(same.hasChange)
        assertEquals(0, same.oldChangedLength)
        assertEquals(0, same.newChangedLength)

        val empty = ClockRoll.diff("", "")
        assertFalse(empty.hasChange)
    }

    @Test fun neverSplitsSurrogatePairs() {
        val old = "a\uD83D\uDE00b" // a😀b
        val curr = "a\uD83D\uDE0Eb" // a😎b
        val d = ClockRoll.diff(old, curr)
        assertTrue(d.hasChange)
        assertEquals(1, d.prefix)
        assertEquals(1, d.suffix)
        assertEquals("\uD83D\uDE00", old.substring(d.oldChangedStart, d.oldChangedEnd))
        assertEquals("\uD83D\uDE0E", curr.substring(d.newChangedStart, d.newChangedEnd))
        assertEquals(1, ClockRoll.codePointCount(old, d.oldChangedStart, d.oldChangedEnd))
    }

    @Test fun anchorRelativeXPreservesScreenPositionAcrossWidthChanges() {
        // Simulates a line widening from 100px to 120px anchored at screenX = 500
        val oldW = 100f
        val newW = 120f
        val charOldLocal = 40f
        for (column in 0..2) {
            val align = column * 0.5f
            val oldViewLeft = 500f - oldW * align
            val newViewLeft = 500f - newW * align
            val oldScreenX = oldViewLeft + charOldLocal

            val rel = ClockRoll.anchorRelX(charOldLocal, oldW, column)
            val frame0ScreenX = newViewLeft + newW * align + rel
            assertEquals("column $column", oldScreenX, frame0ScreenX, 0.001f)
        }
    }

    @Test fun charProgressStaggersAndPreservesSpringOvershoot() {
        assertEquals(0.5f, ClockRoll.charProgress(0.5f, 0, 1), 0.0001f)
        assertEquals(1.05f, ClockRoll.charProgress(1.05f, 0, 1), 0.0001f)

        val first = ClockRoll.charProgress(0.5f, 0, 4)
        val last = ClockRoll.charProgress(0.5f, 3, 4)
        assertTrue("earlier slot should lead later slot", first > last)
        assertEquals(0f, ClockRoll.charProgress(0.01f, 3, 4), 0.0001f)
        assertTrue("overshoot > 1 carries through", ClockRoll.charProgress(1.04f, 3, 4) > 1f)
        assertEquals(1f, ClockRoll.charProgress(1f, 3, 4), 0.0001f)
    }

    @Test fun alphasAreBoundedAndSmoothAtEndpoints() {
        assertEquals(1f, ClockRoll.outAlpha(0f), 0.0001f)
        assertEquals(0f, ClockRoll.outAlpha(1f), 0.0001f)
        assertEquals(0f, ClockRoll.inAlpha(0f), 0.0001f)
        assertEquals(1f, ClockRoll.inAlpha(1f), 0.0001f)
        assertEquals(1f, ClockRoll.inAlpha(1.08f), 0.0001f)
    }

    @Test fun shouldAnimateSnapsWhenScreenWasOffOrNotLiveTick() {
        assertTrue(ClockRoll.shouldAnimate(isTick = true, isVisible = true, wasVisible = true, isInteractive = true, elapsedSeconds = 60L))
        assertFalse(ClockRoll.shouldAnimate(isTick = false, isVisible = true, wasVisible = true, isInteractive = true, elapsedSeconds = 60L))
        assertFalse(ClockRoll.shouldAnimate(isTick = true, isVisible = false, wasVisible = true, isInteractive = true, elapsedSeconds = 60L))
        assertFalse(ClockRoll.shouldAnimate(isTick = true, isVisible = true, wasVisible = false, isInteractive = true, elapsedSeconds = 60L))
        assertFalse(ClockRoll.shouldAnimate(isTick = true, isVisible = true, wasVisible = true, isInteractive = false, elapsedSeconds = 60L))
        assertFalse(ClockRoll.shouldAnimate(isTick = true, isVisible = true, wasVisible = true, isInteractive = true, elapsedSeconds = 180L))
    }
}
