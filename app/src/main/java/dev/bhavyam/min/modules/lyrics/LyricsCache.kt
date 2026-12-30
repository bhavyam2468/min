package dev.bhavyam.min.modules.lyrics

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * File cache under `cacheDir/lyrics/` keyed by SHA-256 of `artist|title`. Stores raw synced LRC,
 * plain lyrics, or a short-TTL negative marker so repeated plays stay instant and offline.
 */
internal class LyricsCache(
    private val dir: File,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {

    sealed interface Entry {
        data class Synced(val lrc: String) : Entry
        data class Plain(val text: String) : Entry
        data object Missing : Entry
    }

    fun get(artist: String, title: String): Entry? {
        val file = fileFor(artist, title)
        if (!file.isFile) return null
        val raw = try {
            file.readText()
        } catch (_: IOException) {
            return null
        }
        if (raw.isEmpty()) {
            file.delete()
            return null
        }
        return when (raw[0]) {
            TAG_MISSING -> {
                if (nowMs() - file.lastModified() >= NEGATIVE_TTL_MS) {
                    file.delete()
                    null
                } else {
                    Entry.Missing
                }
            }
            TAG_SYNCED -> payload(raw)?.let(Entry::Synced) ?: run { file.delete(); null }
            TAG_PLAIN -> payload(raw)?.let(Entry::Plain) ?: run { file.delete(); null }
            else -> {
                file.delete()
                null
            }
        }
    }

    fun putSynced(artist: String, title: String, lrc: String) = write(artist, title, "$TAG_SYNCED\n$lrc")

    fun putPlain(artist: String, title: String, text: String) = write(artist, title, "$TAG_PLAIN\n$text")

    fun putMissing(artist: String, title: String) = write(artist, title, "$TAG_MISSING\n")

    private fun payload(raw: String): String? {
        if (raw.length < 2 || raw[1] != '\n') return null
        return raw.substring(2).takeIf { it.isNotBlank() }
    }

    private fun write(artist: String, title: String, content: String) {
        try {
            if (!dir.exists()) dir.mkdirs()
            val target = fileFor(artist, title)
            val tmp = File(dir, "${target.name}.tmp")
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            }
        } catch (_: IOException) {
            // Cache writes are best-effort.
        }
    }

    private fun fileFor(artist: String, title: String): File = File(dir, "${keyOf(artist, title)}.lrc")

    companion object {
        private const val TAG_SYNCED = 'S'
        private const val TAG_PLAIN = 'P'
        private const val TAG_MISSING = 'N'
        internal const val NEGATIVE_TTL_MS = 24L * 60 * 60 * 1000

        internal fun keyOf(artist: String, title: String): String {
            val normalized = "${artist.trim().lowercase()}|${title.trim().lowercase()}"
            val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray())
            val out = CharArray(digest.size * 2)
            for (i in digest.indices) {
                val b = digest[i].toInt() and 0xFF
                out[i * 2] = HEX[b ushr 4]
                out[i * 2 + 1] = HEX[b and 0x0F]
            }
            return String(out)
        }

        private const val HEX = "0123456789abcdef"
    }
}
