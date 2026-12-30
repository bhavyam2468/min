package dev.bhavyam.min.modules.answers

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SortedFileTest {

    @get:Rule val folder = TemporaryFolder()

    private fun open(vararg lines: String, trailingNewline: Boolean = true): SortedFile {
        val file = File(folder.root, "sorted")
        file.writeText(lines.joinToString("\n") + if (trailingNewline) "\n" else "")
        return SortedFile(RandomAccessFile(file, "r"))
    }

    @Test fun findsEveryLineOfAFileAndNothingBetween() {
        val keys = (0 until 3000).map { "word%05d".format(it * 2) }
        open("  1 license header", "  2 more header", *keys.map { "$it n 1 0 1 0 0000" }.toTypedArray()).use { file ->
            for (key in keys) assertEquals("$key n 1 0 1 0 0000", file.find(key))
            for (n in 0 until 3000) assertNull(file.find("word%05d".format(n * 2 + 1)))
        }
    }

    @Test fun findsTheFirstAndLastLines() {
        open("  header", "apple a", "mango m", "zebra z").use {
            assertEquals("apple a", it.find("apple"))
            assertEquals("zebra z", it.find("zebra"))
        }
    }

    @Test fun missesBeforeBetweenAndAfter() {
        open("  header", "bravo b", "delta d").use {
            assertNull(it.find("alpha"))
            assertNull(it.find("charlie"))
            assertNull(it.find("echo"))
        }
    }

    @Test fun headerLinesAreNeverMatched() {
        open("  1 apple", "banana b").use {
            assertNull(it.find("1"))
            assertNull(it.find(""))
        }
    }

    @Test fun lastLineWithoutANewline() {
        open("alpha a", "omega o", trailingNewline = false).use { assertEquals("omega o", it.find("omega")) }
    }

    @Test fun aKeyIsAWholeWordNotAPrefix() {
        open("run v", "running v", "runs v").use {
            assertNull(it.find("ru"))
            assertEquals("run v", it.find("run"))
            assertEquals("running v", it.find("running"))
        }
    }

    @Test fun linesLongerThanTheReadBuffer() {
        val long = "long " + "x".repeat(5000)
        open("alpha a", long, "omega o").use {
            assertEquals(long, it.find("long"))
            assertEquals("omega o", it.find("omega"))
        }
    }

    @Test fun readsALineByItsOffset() {
        open("  header", "alpha a", "beta b").use {
            assertEquals("alpha a", it.lineAt(9))
            assertEquals("beta b", it.lineAt(17))
        }
    }

    @Test fun anEmptyFileHasNothing() {
        open(trailingNewline = false).use { assertNull(it.find("a")) }
    }
}
