package dev.bhavyam.min.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Handler
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Executor
import java.util.zip.CRC32
import kotlin.math.max

/**
 * The photo behind home: the phone's home-screen wallpaper as min last took it ([WallpaperSync]), kept
 * as a screen-sized copy in the app's own files so it is there at once when min starts. An ephemeral
 * override ([setOverride], e.g. album art in Music Mode) is shown instead without touching the saved
 * user wallpaper on disk. Decoding happens off the main thread; listeners hear when [bitmap] changes.
 */
class Wallpaper(context: Context, private val background: Executor, private val main: Handler) {

    private val file = File(context.filesDir, FILE)
    private val shelf = File(context.filesDir, SHELF)
    private val screen = context.resources.displayMetrics.let { max(it.widthPixels, it.heightPixels) }
    private val listeners = ArrayList<() -> Unit>()

    private var baseBitmap: Bitmap? = null
    private var overrideBitmap: Bitmap? = null

    /** The active wallpaper bitmap: ephemeral override when set, otherwise the user's saved photo. */
    val bitmap: Bitmap? get() = overrideBitmap ?: baseBitmap

    /** The user's persisted non-music wallpaper bitmap, unaffected by [setOverride]. */
    val userBitmap: Bitmap? get() = baseBitmap

    /** What effects are drawn on while there is no picture of the wallpaper ([StandIn]); never the wallpaper itself. */
    var standIn: Bitmap? = null
        set(value) {
            field = value
            if (bitmap == null) notifyListeners()
        }

    /** True while an ephemeral override (such as album art) is replacing the user's wallpaper. */
    val hasOverride: Boolean get() = overrideBitmap != null

    /** Which photo the user's is: the same photo always has the same one (null: there is none). */
    var id: String? = null
        private set

    /** The user's photo, if one is kept, has been read from the disk. */
    var isLoaded = false
        private set
    private val waiting = ArrayList<() -> Unit>()

    init {
        background.execute {
            val photo = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
            val name = photo?.let { nameOf(file) }
            main.post {
                isLoaded = true
                showBase(photo, name)
                for (action in waiting) action()
                waiting.clear()
            }
        }
    }

    /** Runs [action] once the user's photo has been read from the disk (now, if it has). */
    fun whenLoaded(action: () -> Unit) {
        if (isLoaded) action() else waiting += action
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Where the photo showing now came from: on to the next one, back to the one before, or the same one, only sharper. */
    enum class Turn { Next, Previous, Same }

    var turn = Turn.Next
        private set

    /** Sets or clears an ephemeral override bitmap (never written to disk), which is a [turn] from the one before. */
    fun setOverride(next: Bitmap?, turn: Turn) {
        if (overrideBitmap === next) return
        this.turn = turn
        overrideBitmap = next
        notifyListeners()
    }

    /** The kept user photo as a file to read (null: none). */
    fun open(): InputStream? = if (file.exists()) file.inputStream() else null

    /** There is no photo to draw (a live wallpaper): what was kept goes. */
    fun forget() {
        if (baseBitmap == null && !file.exists()) return
        file.delete()
        showBase(null, null)
    }

    /**
     * Takes what [read] gives (run in the background; null: nothing to take) as the user's wallpaper,
     * kept in min's files; [done] gets its colours on the main thread.
     */
    fun take(read: () -> Bitmap?, done: (PhotoColours) -> Unit) {
        background.execute {
            val taken = read() ?: return@execute
            try {
                file.outputStream().use { taken.compress(Bitmap.CompressFormat.WEBP_LOSSY, QUALITY, it) }
            } catch (e: IOException) {
                Log.w(TAG, "couldn't keep the wallpaper", e)
            }
            val colours = PhotoColours.of(taken)
            val name = nameOf(file)
            main.post {
                showBase(taken, name)
                done(colours)
            }
        }
    }

    // ---------------------------------------------------------------- photos kept with saved designs

    /** Puts a copy of the user's photo on the shelf, to come back to; its [id], or null without one. */
    fun keep(): String? {
        val name = id ?: return null
        val copy = kept(name)
        try {
            if (!copy.exists()) file.copyTo(copy.apply { parentFile?.mkdirs() })
        } catch (e: IOException) {
            Log.w(TAG, "couldn't keep a copy of the wallpaper", e)
            return null
        }
        return name
    }

    /** Puts [photo]'s bytes on the shelf (a design from somewhere else brought it); its id, or null if it is no photo. */
    fun keep(photo: ByteArray): String? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(photo, 0, photo.size, size)
        if (size.outWidth !in 1..MOST_SIDE || size.outHeight !in 1..MOST_SIDE) return null
        val name = nameOf(photo)
        return try {
            kept(name).apply { parentFile?.mkdirs() }.writeBytes(photo)
            name
        } catch (e: IOException) {
            Log.w(TAG, "couldn't keep a design's photo", e)
            null
        }
    }

    /** The photo on the shelf called [name] (it may be gone). */
    fun kept(name: String) = File(shelf, name)

    /** Throws out every photo on the shelf but [names]. */
    fun keepOnly(names: Set<String>) {
        shelf.listFiles()?.forEach { if (it.name !in names) it.delete() }
    }

    /** Makes the photo on the shelf called [name] the user's again; [done] once it shows. */
    fun wear(name: String, done: () -> Unit) {
        if (name == id) return
        background.execute {
            val copy = kept(name)
            val photo = BitmapFactory.decodeFile(copy.path) ?: return@execute
            try {
                copy.copyTo(file, overwrite = true)
            } catch (e: IOException) {
                Log.w(TAG, "couldn't put the wallpaper back", e)
                return@execute
            }
            main.post {
                showBase(photo, name)
                done()
            }
        }
    }

    private fun nameOf(photo: File) = nameOf(photo.readBytes())

    private fun nameOf(photo: ByteArray) = CRC32().apply { update(photo) }.value.toString(HEX)

    /** [source] decoded no bigger than the screen needs (null if it can't be read). */
    fun decode(source: ImageDecoder.Source): Bitmap? = try {
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longest = max(info.size.width, info.size.height)
            if (longest > screen) decoder.setTargetSampleSize(longest / screen)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (e: IOException) {
        Log.w(TAG, "couldn't read the photo", e)
        null
    }

    private fun showBase(next: Bitmap?, name: String?) {
        id = name
        turn = Turn.Next
        baseBitmap = next
        notifyListeners()
    }

    private fun notifyListeners() {
        for (i in listeners.indices) listeners[i]()
    }

    private companion object {
        const val FILE = "wallpaper.webp"
        const val SHELF = "designs"
        const val HEX = 16

        /** A photo that comes with a design is no larger than this (px): min never makes one that is. */
        const val MOST_SIDE = 8192
        const val QUALITY = 90
        const val TAG = "min/wallpaper"
    }
}
