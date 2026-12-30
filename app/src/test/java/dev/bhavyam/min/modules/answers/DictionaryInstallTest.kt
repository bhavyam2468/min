package dev.bhavyam.min.modules.answers

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DictionaryInstallTest {

    @get:Rule val folder = TemporaryFolder()

    private fun archive(skip: String? = null): ByteArray {
        val tar = TarFixture().directory("dict/").directory("dict/dbfiles/")
        for (name in DictionaryInstall.FILES) if (name != skip) tar.file("dict/$name", "contents of $name")
        tar.file("dict/index.sense", "not wanted").file("dict/dbfiles/noun.person", "not wanted").file("other/index.noun", "not wanted")
        return tar.gzipped()
    }

    private fun unpack(bytes: ByteArray, into: File, cancelled: () -> Boolean = { false }) =
        DictionaryInstall.unpack(ByteArrayInputStream(bytes), into, cancelled)

    @Test fun keepsOnlyWhatLookupReads() {
        val into = File(folder.root, "out")
        unpack(archive(), into)
        assertEquals(DictionaryInstall.FILES.sorted(), into.list()!!.sorted())
        assertEquals("contents of data.verb", File(into, "data.verb").readText())
    }

    @Test fun nothingBelowTheDictFolderOrOutsideIt() {
        val into = File(folder.root, "out")
        unpack(archive(), into)
        assertEquals("contents of index.noun", File(into, "index.noun").readText())
        assertFalse(File(into, "index.sense").exists())
    }

    @Test fun anArchiveMissingAFileFails() {
        try {
            unpack(archive(skip = "verb.exc"), File(folder.root, "out"))
            fail("accepted")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("verb.exc"))
        }
    }

    @Test fun notAnArchiveFails() {
        try {
            unpack("plain text".toByteArray(), File(folder.root, "out"))
            fail("accepted")
        } catch (_: IOException) {
        }
    }

    @Test fun cancellingStopsTheUnpacking() {
        try {
            unpack(archive(), File(folder.root, "out"), cancelled = { true })
            fail("not cancelled")
        } catch (_: CancellationException) {
        }
    }

    @Test fun sizeCountsTheUnpackedFiles() {
        val into = File(folder.root, "out")
        unpack(archive(), into)
        assertEquals(DictionaryInstall.FILES.sumOf { "contents of $it".length.toLong() }, DictionaryInstall.sizeOf(into))
    }
}
