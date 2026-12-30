package dev.bhavyam.min.modules.answers

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.RandomAccessFile

/**
 * A text file whose lines are sorted by their first word, searched in place: WordNet's index and
 * exception lists run to megabytes, and a lookup only needs the one line, so it is found by bisecting
 * the file's bytes and never loaded. Lines starting with a space (the license header) sort before
 * everything. Not for use from two threads at once.
 */
internal class SortedFile(private val file: RandomAccessFile) : Closeable {

    private val length = file.length()
    private val chunk = ByteArray(CHUNK)

    /** The whole line whose first word is [key], or null. */
    fun find(key: String): String? {
        var low = 0L
        var high = length
        while (low < high) {
            val middle = (low + high) ushr 1
            val start = lineStartAtOrAfter(middle)
            if (start >= high) {
                high = middle
                continue
            }
            val line = readLine(start)
            val text = String(line, Charsets.UTF_8)
            val order = if (text.startsWith(' ')) -1 else text.substringBefore(' ').compareTo(key)
            when {
                order == 0 -> return text
                order < 0 -> low = start + line.size + 1
                else -> high = middle
            }
        }
        return null
    }

    /** The line that starts at byte [offset] (how WordNet's data files are addressed). */
    fun lineAt(offset: Long): String = String(readLine(offset), Charsets.UTF_8)

    override fun close() = file.close()

    /** Where the first line starting at or after [position] begins (the file's end, if none does). */
    private fun lineStartAtOrAfter(position: Long): Long {
        if (position == 0L) return 0L
        var at = position - 1
        while (at < length) {
            file.seek(at)
            val n = file.read(chunk)
            if (n < 0) break
            for (i in 0 until n) if (chunk[i] == NEWLINE) return at + i + 1
            at += n
        }
        return length
    }

    private fun readLine(start: Long): ByteArray {
        val line = ByteArrayOutputStream()
        var at = start
        while (at < length) {
            file.seek(at)
            val n = file.read(chunk)
            if (n < 0) break
            for (i in 0 until n) {
                if (chunk[i] == NEWLINE) {
                    line.write(chunk, 0, i)
                    return line.toByteArray()
                }
            }
            line.write(chunk, 0, n)
            at += n
        }
        return line.toByteArray()
    }

    private companion object {
        const val CHUNK = 512
        const val NEWLINE = '\n'.code.toByte()
    }
}
