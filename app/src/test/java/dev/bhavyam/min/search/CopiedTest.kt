package dev.bhavyam.min.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopiedTest {
    @Test fun onlyWhatWasCopiedAMomentAgoCounts() {
        val now = 10_000_000L
        assertTrue(Copied.isRecent(now, now))
        assertTrue(Copied.isRecent(now - Copied.RECENT_MS, now))
        assertFalse(Copied.isRecent(now - Copied.RECENT_MS - 1, now))
        assertFalse("no time is known", Copied.isRecent(0L, now))
    }
}
