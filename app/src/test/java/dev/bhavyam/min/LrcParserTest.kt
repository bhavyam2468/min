package dev.bhavyam.min

import dev.bhavyam.min.modules.lyrics.LrcParser
import dev.bhavyam.min.modules.lyrics.LrclibClient
import dev.bhavyam.min.modules.lyrics.LyricsCache
import dev.bhavyam.min.music.LyricLine
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun parsesStandardTimestampFormats() {
        val lrc = """
            [00:05]No fraction
            [00:12.5]One digit
            [01:02.34]Two digits
            [02:03.456]Three digits
            [102:03.05]Long track
            [00:01:25]Colon centiseconds
        """.trimIndent()

        val lines = LrcParser.parse(lrc)
        assertEquals(
            listOf(
                LyricLine(1_250L, "Colon centiseconds"),
                LyricLine(5_000L, "No fraction"),
                LyricLine(12_500L, "One digit"),
                LyricLine(62_340L, "Two digits"),
                LyricLine(123_456L, "Three digits"),
                LyricLine(6_123_050L, "Long track"),
            ),
            lines,
        )
    }

    @Test
    fun expandsMultipleTimestampsOnOneLineAndSortsChronologically() {
        val lrc = """
            [00:30.00]Verse two
            [00:12.00][01:02.50]Chorus
            [00:05.00]Verse one
        """.trimIndent()

        assertEquals(
            listOf(
                LyricLine(5_000L, "Verse one"),
                LyricLine(12_000L, "Chorus"),
                LyricLine(30_000L, "Verse two"),
                LyricLine(62_500L, "Chorus"),
            ),
            LrcParser.parse(lrc),
        )
    }

    @Test
    fun stripsMetadataTagsAndAppliesPositiveAndNegativeOffset() {
        val positiveOffset = """
            [ti:Sample Song]
            [ar:Sample Artist]
            [al:Sample Album]
            [by:Transcriber]
            [length:03:20]
            [offset:+500]
            [00:00.20]Clamped to zero
            [00:10.00]Shifted earlier
        """.trimIndent()

        assertEquals(
            listOf(
                LyricLine(0L, "Clamped to zero"),
                LyricLine(9_500L, "Shifted earlier"),
            ),
            LrcParser.parse(positiveOffset),
        )

        val negativeOffset = """
            [offset:-750]
            [00:10.00]Delayed later
        """.trimIndent()

        assertEquals(
            listOf(LyricLine(10_750L, "Delayed later")),
            LrcParser.parse(negativeOffset),
        )
    }

    @Test
    fun ignoresBlankInstrumentalMarkersAndStripsEnhancedWordTags() {
        val lrc = """
            [00:01.00]
            [00:05.00]   
            [00:10.00]<00:10.00>Hello <00:10.50>world
            [00:15.00]Still here <3
            [00:20.00][00:40.00]   
            [00:25.00][Chorus] Keep bracketed text
        """.trimIndent()

        assertEquals(
            listOf(
                LyricLine(10_000L, "Hello world"),
                LyricLine(15_000L, "Still here <3"),
                LyricLine(25_000L, "[Chorus] Keep bracketed text"),
            ),
            LrcParser.parse(lrc),
        )
    }

    @Test
    fun handlesEdgeCasesBomCrlfAndMetadataOnly() {
        assertEquals(emptyList<LyricLine>(), LrcParser.parse(""))
        assertEquals(emptyList<LyricLine>(), LrcParser.parse("   \n\t  "))
        assertEquals(emptyList<LyricLine>(), LrcParser.parse("[ar:Artist]\r\n[ti:Title]\r\nNot a timestamp"))
        assertEquals(
            listOf(LyricLine(1_000L, "Line one"), LyricLine(2_000L, "Line two")),
            LrcParser.parse("\uFEFF[00:01.00]Line one\r\n[00:02.00]Line two\r\n"),
        )
    }

    @Test
    fun parsesPlainLyricsStrippingBlankLinesAndBom() {
        val plain = "\uFEFF  First line  \r\n\r\nSecond line\n   \nThird line"
        assertEquals(listOf("First line", "Second line", "Third line"), LrcParser.parsePlain(plain))
        assertEquals(emptyList<String>(), LrcParser.parsePlain("  \n "))
    }

    @Test
    fun indexAtHandlesBoundariesDuplicatesAndEmptyList() {
        assertEquals(-1, LrcParser.indexAt(emptyList(), 0L))
        assertEquals(-1, LrcParser.indexAt(emptyList(), 5_000L))

        val single = listOf(LyricLine(3_000L, "Only"))
        assertEquals(-1, LrcParser.indexAt(single, 0L))
        assertEquals(-1, LrcParser.indexAt(single, 2_999L))
        assertEquals(0, LrcParser.indexAt(single, 3_000L))
        assertEquals(0, LrcParser.indexAt(single, 99_000L))

        val lines = listOf(
            LyricLine(1_000L, "A"),
            LyricLine(2_000L, "B1"),
            LyricLine(2_000L, "B2"),
            LyricLine(5_000L, "C"),
        )
        assertEquals(-1, LrcParser.indexAt(lines, -500L))
        assertEquals(-1, LrcParser.indexAt(lines, 999L))
        assertEquals(0, LrcParser.indexAt(lines, 1_000L))
        assertEquals(0, LrcParser.indexAt(lines, 1_999L))
        assertEquals(2, LrcParser.indexAt(lines, 2_000L))
        assertEquals(2, LrcParser.indexAt(lines, 4_999L))
        assertEquals(3, LrcParser.indexAt(lines, 5_000L))
        assertEquals(3, LrcParser.indexAt(lines, 120_000L))
    }

    @Test
    fun cleansCommonTitleAndArtistNoise() {
        assertEquals("Bohemian Rhapsody", LrclibClient.cleanTitle("Bohemian Rhapsody (Remastered 2011)"))
        assertEquals("Bohemian Rhapsody", LrclibClient.cleanTitle("Bohemian Rhapsody - Remastered 2011"))
        assertEquals("Dreams", LrclibClient.cleanTitle("Dreams - 2004 Remaster"))
        assertEquals("Blinding Lights", LrclibClient.cleanTitle("Blinding Lights (feat. Rosalía)"))
        assertEquals("Levitating", LrclibClient.cleanTitle("Levitating [ft. DaBaby]"))
        assertEquals("Circles", LrclibClient.cleanTitle("Circles - Single Version"))
        assertEquals("Tyler, The Creator", LrclibClient.cleanArtist("Tyler, The Creator"))
        assertEquals("Daft Punk", LrclibClient.cleanArtist("Daft Punk feat. Pharrell Williams"))
    }

    @Test
    fun cacheStoresSyncedPlainAndExpiringNegativeMarker() {
        val dir = Files.createTempDirectory("lyrics-cache-test").toFile()
        try {
            var now = 1_000_000L
            val cache = LyricsCache(dir) { now }

            assertNull(cache.get("Artist", "Song"))

            cache.putSynced("Artist", "Song", "[00:01.00]Hi")
            assertEquals(LyricsCache.Entry.Synced("[00:01.00]Hi"), cache.get(" artist ", "SONG"))

            cache.putPlain("Artist", "Plain", "Hello\nWorld")
            assertEquals(LyricsCache.Entry.Plain("Hello\nWorld"), cache.get("Artist", "Plain"))

            cache.putMissing("Artist", "Instrumental")
            val file = dir.listFiles()?.first { it.name == "${LyricsCache.keyOf("Artist", "Instrumental")}.lrc" }!!
            assertTrue(file.setLastModified(now))
            assertEquals(LyricsCache.Entry.Missing, cache.get("Artist", "Instrumental"))

            now += LyricsCache.NEGATIVE_TTL_MS + 1L
            assertNull(cache.get("Artist", "Instrumental"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
