package dev.bhavyam.min.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Log
import android.util.Size
import java.io.IOException

/**
 * A small picture of a result — a photo, or a document's first page — made on a background thread
 * the first time it is shown. Returns null when there is nothing to show (gone, unreadable).
 */
fun interface Thumbnail {
    fun load(context: Context, size: Int): Bitmap?

    companion object {
        private const val PDF = "application/pdf"
        private const val TAG = "min/thumbnail"

        /** What the phone's media store keeps for an image or a video, or a document's first page. */
        fun of(uri: (Context) -> Uri, mime: String?): Thumbnail? = when {
            mime == PDF -> Thumbnail { context, size -> firstPage(context, uri(context), size) }
            mime != null && (mime.startsWith("image/") || mime.startsWith("video/")) -> Thumbnail { context, size ->
                try {
                    context.contentResolver.loadThumbnail(uri(context), Size(size, size), null)
                } catch (e: IOException) {
                    Log.w(TAG, "no picture of $mime", e)
                    null
                }
            }
            else -> null
        }

        /** A PDF's first page on white, its longest side [size]. */
        private fun firstPage(context: Context, uri: Uri, size: Int): Bitmap? = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                PdfRenderer(fd).use { pdf ->
                    if (pdf.pageCount == 0) return null
                    pdf.openPage(0).use { page ->
                        val scale = size / maxOf(page.width, page.height).toFloat()
                        val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "couldn't read a PDF", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "not allowed to read a PDF", e)
            null
        }
    }
}
