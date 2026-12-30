package dev.bhavyam.min.modules.answers

import java.io.ByteArrayInputStream
import java.io.EOFException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TarReaderTest {

    private fun body(tar: TarReader): String {
        val text = StringBuilder()
        val buffer = ByteArray(7)
        while (true) {
            val n = tar.read(buffer)
            if (n < 0) return text.toString()
            text.append(String(buffer, 0, n))
        }
    }

    private fun reader(fixture: TarFixture) = TarReader(ByteArrayInputStream(fixture.bytes()))

    @Test fun readsEntriesInOrderWithTheirBodies() {
        val long = "x".repeat(1300)
        val tar = reader(TarFixture().directory("dict/").file("dict/a", "alpha").file("dict/b", long))
        val dir = tar.next()!!
        assertEquals("dict/", dir.path)
        assertFalse(dir.isFile)
        val a = tar.next()!!
        assertEquals("dict/a", a.path)
        assertTrue(a.isFile)
        assertEquals(5L, a.size)
        assertEquals("alpha", body(tar))
        assertEquals(long, tar.next().let { body(tar) })
        assertNull(tar.next())
    }

    @Test fun skipsBodiesThatWereNotRead() {
        val tar = reader(TarFixture().file("one", "1".repeat(600)).file("two", "2"))
        assertEquals("one", tar.next()!!.path)
        assertEquals("two", tar.next()!!.path)
        assertEquals("2", body(tar))
    }

    @Test fun emptyFileHasNoBody() {
        val tar = reader(TarFixture().file("empty", "").file("next", "n"))
        assertEquals(0L, tar.next()!!.size)
        assertEquals("", body(tar))
        assertEquals("next", tar.next()!!.path)
    }

    @Test fun joinsUstarPrefixAndName() {
        val fixture = TarFixture().file("name", "x")
        val bytes = fixture.bytes()
        "ustar".toByteArray().copyInto(bytes, 257)
        "some/long/dir".toByteArray().copyInto(bytes, 345)
        assertEquals("some/long/dir/name", TarReader(ByteArrayInputStream(bytes)).next()!!.path)
    }

    @Test fun emptyStreamIsAnEmptyArchive() {
        assertNull(TarReader(ByteArrayInputStream(ByteArray(0))).next())
    }

    @Test fun truncatedArchivesFail() {
        val whole = TarFixture().file("a", "hello").bytes()
        for (cut in listOf(100, 512 + 2)) {
            val tar = TarReader(ByteArrayInputStream(whole.copyOf(cut)))
            try {
                tar.next()
                body(tar)
                tar.next()
                fail("cut at $cut was accepted")
            } catch (_: EOFException) {
            }
        }
    }
}
