package dev.bhavyam.min.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {

    @Test
    fun versionsCompareNumberByNumber() {
        assertTrue(Release.isNewer("1.10.0", "1.9.3"))
        assertTrue(Release.isNewer("1.0.1", "1.0"))
        assertTrue(Release.isNewer("2", "1.9.9"))
        assertFalse(Release.isNewer("1.0", "1.0.0"))
        assertFalse(Release.isNewer("1.0.0", "1.0.1"))
        assertFalse(Release.isNewer("nightly", "1.0.0"))
    }

    @Test
    fun theNewsIsTheFirstThingTheNotesSayWithoutMarkup() {
        assertEquals("Tasks are added again.", Release.newsOf("## What's new\n\n- **Tasks** are added again.\n- More"))
        assertEquals("", Release.newsOf("\n# Only a heading\n"))
        val long = Release.newsOf("word ".repeat(60))
        assertTrue(long.length <= 141 && long.endsWith("word…"))
    }

    @Test
    fun itAsksOnceADay() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(Updates.isDue(0L, day))
        assertFalse(Updates.isDue(day, day + day - 1))
        assertTrue(Updates.isDue(day, 2 * day))
        assertTrue(Updates.isDue(5 * day, day)) // the clock was set back
    }
}
