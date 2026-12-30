package dev.bhavyam.min.ui.search

import dev.bhavyam.min.ui.search.TypingDiff.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingDiffTest {

    @Test
    fun identicalTextProducesNone() {
        val edit = TypingDiff.diff("whatsapp", "whatsapp")
        assertEquals(Kind.NONE, edit.kind)
        assertEquals(0, edit.insertedCount)
        assertEquals(0, edit.removedCount)
    }

    @Test
    fun singleCharInsertAtEndMiddleAndStart() {
        val end = TypingDiff.diff("hel", "hell")
        assertEquals(Kind.INSERT_CHAR, end.kind)
        assertEquals(3, end.start)
        assertEquals(4, end.insertedEnd)
        assertEquals(1, end.insertedClusters)

        val mid = TypingDiff.diff("hllo", "hello")
        assertEquals(Kind.INSERT_CHAR, mid.kind)
        assertEquals(1, mid.start)
        assertEquals(2, mid.insertedEnd)

        val start = TypingDiff.diff("ello", "hello")
        assertEquals(Kind.INSERT_CHAR, start.kind)
        assertEquals(0, start.start)
        assertEquals(1, start.insertedEnd)
    }

    @Test
    fun singleCharDeleteAtEndMiddleAndStart() {
        val end = TypingDiff.diff("hello", "hell")
        assertEquals(Kind.DELETE_CHAR, end.kind)
        assertEquals(4, end.start)
        assertEquals(5, end.removedEnd)
        assertEquals(1, end.removedClusters)

        val mid = TypingDiff.diff("hello", "hllo")
        assertEquals(Kind.DELETE_CHAR, mid.kind)
        assertEquals(1, mid.start)
        assertEquals(2, mid.removedEnd)

        val start = TypingDiff.diff("hello", "ello")
        assertEquals(Kind.DELETE_CHAR, start.kind)
        assertEquals(0, start.start)
        assertEquals(1, start.removedEnd)
    }

    @Test
    fun repeatedLetterEditAlignsToCursor() {
        val insertStart = TypingDiff.diff("aa", "aaa", cursorAfter = 1)
        assertEquals(Kind.INSERT_CHAR, insertStart.kind)
        assertEquals(0, insertStart.start)
        assertEquals(1, insertStart.insertedEnd)

        val deleteStart = TypingDiff.diff("aaa", "aa", cursorAfter = 0)
        assertEquals(Kind.DELETE_CHAR, deleteStart.kind)
        assertEquals(0, deleteStart.start)
        assertEquals(1, deleteStart.removedEnd)
    }

    @Test
    fun pasteAndSwipeClassifyAsInsertSweep() {
        val paste = TypingDiff.diff("", "hello world")
        assertEquals(Kind.INSERT_SWEEP, paste.kind)
        assertEquals(0, paste.start)
        assertEquals(11, paste.insertedEnd)
        assertEquals(11, paste.insertedClusters)

        val swipe = TypingDiff.diff("get ", "get coffee")
        assertEquals(Kind.INSERT_SWEEP, swipe.kind)
        assertEquals(4, swipe.start)
        assertEquals(10, swipe.insertedEnd)
        assertEquals(6, swipe.insertedClusters)
    }

    @Test
    fun completionAcceptClassifiesInsertedSuffix() {
        val append = TypingDiff.diff("wha", "whatsApp")
        assertEquals(Kind.INSERT_SWEEP, append.kind)
        assertEquals(3, append.start)
        assertEquals(8, append.insertedEnd)
        assertEquals(5, append.insertedClusters)
    }

    @Test
    fun multiCharDeleteAndAutocorrectReplace() {
        val cleared = TypingDiff.diff("hello world", "")
        assertEquals(Kind.DELETE_RANGE, cleared.kind)
        assertEquals(0, cleared.start)
        assertEquals(11, cleared.removedEnd)
        assertEquals(11, cleared.removedClusters)

        val autocorrect = TypingDiff.diff("teh", "the")
        assertEquals(Kind.REPLACE, autocorrect.kind)
        assertEquals(1, autocorrect.start)
        assertEquals(3, autocorrect.removedEnd)
        assertEquals(3, autocorrect.insertedEnd)
    }

    @Test
    fun emojiClustersStayWholeAndCountAsOne() {
        // Surrogate pair
        val fire = TypingDiff.diff("hi ", "hi 🔥")
        assertEquals(Kind.INSERT_CHAR, fire.kind)
        assertEquals(3, fire.start)
        assertEquals(5, fire.insertedEnd)
        assertEquals(1, fire.insertedClusters)

        // Swapping emojis with identical high surrogate must not split surrogate pair
        val swap = TypingDiff.diff("a😀", "a😁")
        assertEquals(Kind.REPLACE, swap.kind)
        assertEquals(1, swap.start)
        assertEquals(3, swap.removedEnd)
        assertEquals(3, swap.insertedEnd)
        assertEquals(1, swap.insertedClusters)
        assertEquals(1, swap.removedClusters)

        // Skin tone modifier added to wave
        val tone = TypingDiff.diff("👋", "👋🏽")
        assertEquals(Kind.REPLACE, tone.kind)
        assertEquals(0, tone.start)
        assertEquals(1, tone.insertedClusters)
        assertEquals(1, tone.removedClusters)

        // ZWJ family emoji deleted as a single character
        val family = "👨‍👩‍👧‍👦"
        val delFamily = TypingDiff.diff("ok $family", "ok ")
        assertEquals(Kind.DELETE_CHAR, delFamily.kind)
        assertEquals(3, delFamily.start)
        assertEquals(1, delFamily.removedClusters)

        // Regional indicator flags count as 1 cluster each
        assertEquals(1, TypingDiff.countClusters("🇮🇳", 0, "🇮🇳".length))
        assertEquals(2, TypingDiff.countClusters("🇮🇳🇺🇸", 0, "🇮🇳🇺🇸".length))

        // Variation selector heart counts as 1 cluster
        assertEquals(1, TypingDiff.countClusters("❤️", 0, "❤️".length))
    }

    @Test
    fun combiningMarksStayAttachedToBaseChar() {
        val accented = TypingDiff.diff("cafe", "cafe\u0301")
        assertEquals(Kind.REPLACE, accented.kind)
        assertEquals(3, accented.start)
        assertEquals(1, accented.removedClusters)
        assertEquals(1, accented.insertedClusters)
    }

    @Test
    fun rtlAndMultilineEditsDiffCleanly() {
        val rtlInsert = TypingDiff.diff("مرحب", "مرحبا")
        assertEquals(Kind.INSERT_CHAR, rtlInsert.kind)
        assertEquals(4, rtlInsert.start)
        assertEquals(1, rtlInsert.insertedClusters)

        val newline = TypingDiff.diff("line 1", "line 1\n")
        assertEquals(Kind.INSERT_CHAR, newline.kind)
        assertEquals(6, newline.start)
    }

    @Test
    fun mutableEditReusesCleanlyAcrossSequence() {
        val reused = TypingDiff.MutableEdit()
        TypingDiff.diffInto("", "a", reused)
        assertEquals(Kind.INSERT_CHAR, reused.kind)
        assertEquals(1, reused.insertedCount)

        TypingDiff.diffInto("a", "a", reused)
        assertEquals(Kind.NONE, reused.kind)
        assertEquals(0, reused.insertedCount)
        assertEquals(0, reused.removedCount)

        TypingDiff.diffInto("a", "", reused)
        assertEquals(Kind.DELETE_CHAR, reused.kind)
        assertEquals(1, reused.removedCount)
    }

    @Test
    fun sweepAndStaggerProgressMoveLeftToRightWithinBounds() {
        val n = 6
        for (i in 0 until n) {
            assertEquals(0f, TypingDiff.sweepProgress(0f, i, n), 0.0001f)
            assertEquals(1f, TypingDiff.sweepProgress(1f, i, n), 0.0001f)
            assertEquals(0f, TypingDiff.staggerProgress(0f, i, n), 0.0001f)
            assertEquals(1f, TypingDiff.staggerProgress(1f, i, n), 0.0001f)
        }
        // Mid-sweep: earlier characters are strictly ahead of later ones
        val midFirst = TypingDiff.sweepProgress(0.45f, 0, n)
        val midLast = TypingDiff.sweepProgress(0.45f, n - 1, n)
        assertTrue("Expected first ($midFirst) > last ($midLast)", midFirst > midLast)

        // Monotonic in global progress
        var prev = 0f
        for (step in 0..20) {
            val cur = TypingDiff.sweepProgress(step / 20f, 3, n)
            assertTrue(cur >= prev)
            prev = cur
        }

        // Single-item degenerate case
        assertEquals(0.5f, TypingDiff.sweepProgress(0.5f, 0, 1), 0.0001f)
    }

    @Test
    fun advanceCompletionTracksMatchingPrefixAndClearsOnDivergence() {
        assertEquals("atsApp", TypingDiff.advanceCompletion("hatsApp", "w", "wh"))
        assertEquals("atsApp", TypingDiff.advanceCompletion("hatsApp", "W", "WH"))
        assertEquals("App", TypingDiff.advanceCompletion("hatsApp", "w", "whats"))
        assertEquals("", TypingDiff.advanceCompletion("hatsApp", "w", "whatsapp"))
        assertEquals("", TypingDiff.advanceCompletion("hatsApp", "w", "wx"))
        assertEquals("", TypingDiff.advanceCompletion("hatsApp", "wh", "w"))
        assertEquals("", TypingDiff.advanceCompletion("", "w", "wh"))
    }
}
