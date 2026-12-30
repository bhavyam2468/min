package dev.bhavyam.min.modules.spotify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.bhavyam.min.core.Thumbnail
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Disk-backed cover art loader for Spotify search items. `Thumbs` already runs [Thumbnail.load]
 * off the main thread and keeps decoded bitmaps in an in-memory LRU cache, so this only handles
 * bounded disk caching and downscaled decoding.
 */
internal object SpotifyThumbnails {

    fun of(url: String): Thumbnail? {
        if (url.isEmpty()) return null
        return Thumbnail { context, size -> load(context, url, size.coerceAtLeast(1)) }
    }

    private fun load(context: Context, url: String, size: Int): Bitmap? {
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val file = File(dir, hash(url))
        if (!file.exists()) {
            val bytes = download(url) ?: return null
            writeQuietly(file, bytes)
            trimCache(dir)
            return decodeSampled(bytes, size)
        }
        file.setLastModified(System.currentTimeMillis())
        return decodeSampled(file, size)
    }

    private fun download(url: String): ByteArray? {
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return null
        }
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode !in 200..299) null else connection.inputStream.use { it.readBytes() }
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun decodeSampled(bytes: ByteArray, size: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, size) }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun decodeSampled(file: File, size: Int): Bitmap? {
        val path = file.absolutePath
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, size) }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun sampleSize(w: Int, h: Int, target: Int): Int {
        if (w <= 0 || h <= 0) return 1
        var sample = 1
        while (w / (sample * 2) >= target && h / (sample * 2) >= target) sample *= 2
        return sample
    }

    private fun writeQuietly(file: File, bytes: ByteArray) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) tmp.delete()
        } catch (_: IOException) {
            // Disk cache is best-effort.
        }
    }

    private fun trimCache(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortBy { it.lastModified() }
        for (i in 0 until files.size - TRIM_TO) files[i].delete()
    }

    private fun hash(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(24)
        for (i in 0 until 12) sb.append(String.format("%02x", digest[i]))
        return sb.toString()
    }

    private const val CACHE_DIR = "spotify_art"
    private const val TIMEOUT_MS = 5_000
    private const val MAX_FILES = 160
    private const val TRIM_TO = 120
}
