package dev.bhavyam.min.modules.answers

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException
import java.util.zip.GZIPInputStream

/**
 * Unpacks the dictionary: of everything in WordNet's `.tar.gz` (sense indexes, source files,
 * 60 MB in all) only the [FILES] a lookup reads are kept.
 */
internal object DictionaryInstall {

    /** Per part of speech: the index, the synsets, and the exception list of irregular forms. */
    val FILES: List<String> = Pos.entries.flatMap { listOf("index.${it.file}", "data.${it.file}", "${it.file}.exc") }

    /**
     * Streams [archive] (a gzipped tar) and writes the [FILES] into [into], which is created.
     * Throws [IOException] if the archive is damaged or lacks one of them, and [CancellationException]
     * as soon as [cancelled] says so; either way, what was written is the caller's to delete.
     */
    fun unpack(archive: InputStream, into: File, cancelled: () -> Boolean) {
        if (!into.mkdirs()) throw IOException("cannot create $into")
        val tar = TarReader(GZIPInputStream(archive, BUFFER))
        val buffer = ByteArray(BUFFER)
        val written = HashSet<String>()
        while (true) {
            val entry = tar.next() ?: break
            val name = entry.path.removePrefix(ROOT)
            if (!entry.isFile || name == entry.path || name !in FILES) continue
            File(into, name).outputStream().use { out ->
                while (true) {
                    if (cancelled()) throw CancellationException()
                    val n = tar.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
            }
            written += name
        }
        val missing = FILES - written
        if (missing.isNotEmpty()) throw IOException("the archive lacks $missing")
    }

    /** What the unpacked files take on disk, in bytes. */
    fun sizeOf(dir: File): Long = FILES.sumOf { File(dir, it).length() }

    /** The one folder the archive keeps everything in. */
    private const val ROOT = "dict/"
    private const val BUFFER = 16 * 1024
}
