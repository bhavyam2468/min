package dev.bhavyam.min.ui.search

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import dev.bhavyam.min.search.SearchItem
import java.util.concurrent.Executor

/**
 * Results' pictures, made once on [background] and kept while there is room. [get] answers at once
 * from what is kept and otherwise starts making it, calling back on the main thread when it's ready.
 */
class Thumbs(private val context: Context, private val background: Executor) {

    private val main = Handler(Looper.getMainLooper())
    private val kept = object : LruCache<String, Bitmap>(KEEP_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val making = HashSet<String>()

    /** Asked for once, and there was nothing to show (a person without a photo). */
    private val none = HashSet<String>()

    /** [item]'s picture at [size] px if it is ready; otherwise null, and [ready] runs once it is. */
    fun get(item: SearchItem, size: Int, ready: () -> Unit): Bitmap? {
        val thumbnail = item.thumbnail ?: return null
        val key = "${item.id}@$size"
        kept.get(key)?.let { return it }
        if (key in none || !making.add(key)) return null
        background.execute {
            val made = thumbnail.load(context, size)
            main.post {
                making.remove(key)
                if (made == null) {
                    none += key
                } else {
                    kept.put(key, made)
                    ready()
                }
            }
        }
        return null
    }

    private companion object {
        const val KEEP_BYTES = 12 * 1024 * 1024
    }
}
