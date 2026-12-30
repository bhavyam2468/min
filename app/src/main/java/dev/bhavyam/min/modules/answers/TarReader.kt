package dev.bhavyam.min.modules.answers

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * Reads a tar archive from a stream, one entry at a time, and nothing else: the dictionary comes as
 * a `.tar.gz` and only a few of its files are wanted, so the rest are skipped as they stream past.
 * Understands the plain and ustar headers WordNet's archive uses; extended headers (very long
 * names, huge files) are not supported.
 */
internal class TarReader(private val input: InputStream) {

    /** A file or directory in the archive; [path] is its full path. */
    class Entry(val path: String, val size: Long, val isFile: Boolean)

    private val header = ByteArray(BLOCK)
    private var unread = 0L
    private var padding = 0L

    /** The next entry, with its body ready to [read]; null at the end of the archive. */
    fun next(): Entry? {
        skip(unread + padding)
        if (!readHeader() || header.all { it == ZERO }) return null
        val size = octal(SIZE_AT, SIZE_LENGTH)
        unread = size
        padding = (BLOCK - size % BLOCK) % BLOCK
        val type = header[TYPE_AT]
        val prefix = if (text(MAGIC_AT, MAGIC.length) == MAGIC) text(PREFIX_AT, PREFIX_LENGTH) else ""
        val name = text(0, NAME_LENGTH)
        return Entry(if (prefix.isEmpty()) name else "$prefix/$name", size, type == FILE || type == ZERO)
    }

    /** Reads some of the current entry's body into [buffer]; -1 once it is all read. */
    fun read(buffer: ByteArray): Int {
        if (unread == 0L) return -1
        val n = input.read(buffer, 0, minOf(buffer.size.toLong(), unread).toInt())
        if (n < 0) throw EOFException("the archive ends inside a file")
        unread -= n
        return n
    }

    private fun readHeader(): Boolean {
        var done = 0
        while (done < BLOCK) {
            val n = input.read(header, done, BLOCK - done)
            if (n < 0) {
                if (done == 0) return false
                throw EOFException("the archive ends inside a header")
            }
            done += n
        }
        return true
    }

    private fun skip(count: Long) {
        var left = count
        while (left > 0) {
            val skipped = input.skip(left)
            if (skipped > 0) {
                left -= skipped
            } else if (input.read() < 0) {
                throw EOFException("the archive ends inside a file")
            } else {
                left--
            }
        }
    }

    /** The text at [at], up to its first NUL. */
    private fun text(at: Int, length: Int): String {
        var end = at
        while (end < at + length && header[end] != ZERO) end++
        return String(header, at, end - at, Charsets.UTF_8)
    }

    private fun octal(at: Int, length: Int): Long {
        val digits = text(at, length).trim()
        if (digits.isEmpty()) return 0
        return digits.toLongOrNull(OCTAL) ?: throw IOException("bad size in tar header: $digits")
    }

    private companion object {
        const val BLOCK = 512
        const val NAME_LENGTH = 100
        const val SIZE_AT = 124
        const val SIZE_LENGTH = 12
        const val TYPE_AT = 156
        const val MAGIC_AT = 257
        const val PREFIX_AT = 345
        const val PREFIX_LENGTH = 155
        const val OCTAL = 8
        const val MAGIC = "ustar"
        const val ZERO = 0.toByte()
        const val FILE = '0'.code.toByte()
    }
}
