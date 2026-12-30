package dev.bhavyam.min.modules.answers

import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** Builds small tar archives for tests, the way `tar` lays them out: a 512-byte header, the body, padding to 512. */
internal class TarFixture {
    private val out = ByteArrayOutputStream()

    fun file(path: String, body: String): TarFixture = entry(path, body.toByteArray(), '0')

    fun directory(path: String): TarFixture = entry(path, ByteArray(0), '5')

    fun entry(path: String, body: ByteArray, type: Char): TarFixture {
        val header = ByteArray(512)
        path.toByteArray().copyInto(header)
        String.format("%011o", body.size).toByteArray().copyInto(header, 124)
        header[156] = type.code.toByte()
        out.write(header)
        out.write(body)
        out.write(ByteArray((512 - body.size % 512) % 512))
        return this
    }

    /** The archive, ended by the two empty blocks tar writes. */
    fun bytes(): ByteArray = out.toByteArray() + ByteArray(1024)

    fun gzipped(): ByteArray = ByteArrayOutputStream().also { sink -> GZIPOutputStream(sink).use { it.write(bytes()) } }.toByteArray()
}
