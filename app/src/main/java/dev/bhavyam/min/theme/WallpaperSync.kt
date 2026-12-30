package dev.bhavyam.min.theme

import android.app.WallpaperManager
import dev.bhavyam.min.R
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RenderNode
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Environment
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.util.Log
import dev.bhavyam.min.motion.SpringSpec
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Phone's wallpaper is min's wallpaper: whatever the user sets on the phone's home screen, min takes
 * with its colours; and whenever min changes the wallpaper (user photo effects, album art, or
 * restoring the user's photo), min updates the phone's home-screen wallpaper with its effects
 * ([WallpaperManager.FLAG_SYSTEM]) and the lock-screen wallpaper with the clean, un-effected image
 * ([WallpaperManager.FLAG_LOCK]).
 */
class WallpaperSync(
    private val context: Context,
    private val wallpaper: Wallpaper,
    private val theme: ThemeStore,
    private val prefs: SharedPreferences,
    private val main: Handler,
    private val spring: () -> SpringSpec,
) {

    private data class VisualKey(val wallOn: Boolean, val fx: WallFx, val tintHue: Float)

    private val manager = WallpaperManager.getInstance(context)

    /** Only the real min puts wallpapers on the phone: two of them side by side would keep dressing each other's. */
    private val mayWrite = context.resources.getBoolean(R.bool.sets_wallpaper)

    /** The user went to set a wallpaper from min's editor: the next one is shown even if min's wall was off. */
    private var expected = false

    /** Hears the colours of a wallpaper the user set while an album cover is worn over it. */
    var onUnderneath: ((PhotoColours) -> Unit)? = null

    /** Guards against [follow] re-reading a wallpaper min itself just wrote. */
    @Volatile
    private var pushing = false

    @Volatile
    private var lastPushedId = 0

    /** One wallpaper at a time, in the order they were asked for: two at once could land the wrong way round. */
    private val writer = Executors.newSingleThreadExecutor()

    @Volatile
    private var pushGen = 0
    private var pendingPush: Runnable? = null
    private var lastVisualKey = visualKey(theme.tokens)

    init {
        manager.addOnColorsChangedListener({ _, which -> if (which and WallpaperManager.FLAG_SYSTEM != 0) follow() }, main)
        theme.addListener { t ->
            val key = visualKey(t.tokens)
            // The phone's wallpaper wears the upright look; on its side min only draws its own.
            if (theme.wide || key == lastVisualKey) return@addListener
            lastVisualKey = key
            val bmp = wallpaper.bitmap ?: return@addListener
            if (t.tokens.wallOn) push(bmp, t)
        }
        follow()
    }

    /** The user is off to choose a wallpaper for min. */
    fun expect() {
        expected = true
    }

    /** The user showed min the wallpaper there is: a picture of the bare screen. */
    fun take(shot: ImageDecoder.Source) = wallpaper.take({ wallpaper.decode(shot) }) { c ->
        prefs.edit().putInt(KEY, manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)).putBoolean(KEY_MINE, false).apply()
        show(c, always = true)
    }

    /** The colours of the phone's wallpaper as Android tells them to anyone, for a look on it before min may read it. */
    fun guess(): PhotoColours? = manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.let { c ->
        PhotoColours.of(listOfNotNull(c.primaryColor, c.primaryColor, c.secondaryColor, c.tertiaryColor).map { it.toArgb() }.toIntArray())
    }

    /**
     * Whatever wallpaper the user set on the phone since min last looked is min's too, even if min's wall
     * was off or an album cover is worn over it (then it waits underneath). min's own pictures are told
     * from the user's by the ids Android gives them.
     */
    fun follow() {
        // Stopped halfway through putting up one of its own, min can't tell whose the one there is: it is taken for its own.
        if (pushing || prefs.getBoolean(KEY_HALFWAY, false)) return
        val id = manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
        val known = prefs.contains(KEY)
        val isSet = isUsers(id, prefs.getInt(KEY, 0).takeIf { known }, lastPushedId)
        if (isSet) prefs.edit().putBoolean(KEY_MINE, false).apply()
        // Only once it is sure there is no picture of it, and only for a wallpaper it hasn't been made for yet.
        wallpaper.whenLoaded {
            if (wallpaper.userBitmap == null && (isSet || wallpaper.standIn == null)) wallpaper.standIn = manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.let(StandIn::of)
        }
        // One worn without having been read (min wasn't allowed to) is read once it can be.
        val unread = !wallpaper.hasOverride && theme.tokens.wallOn && wallpaper.isLoaded && wallpaper.userBitmap == null
        if (known && !isSet && !unread) return
        if (manager.wallpaperInfo != null || !Environment.isExternalStorageManager()) {
            // min can't draw it (it is alive, or not min's to read), so it shows through home as it is.
            prefs.edit().putInt(KEY, id).apply()
            if (!isSet) return
            wallpaper.forget()
            show(guess() ?: PhotoColours(theme.tokens.wallLight, 0f, 0f), always = true)
            return
        }
        if (prefs.getBoolean(KEY_MINE, false)) return
        wallpaper.take(::read) { c ->
            prefs.edit().putInt(KEY, id).apply()
            show(c, always = expected || isSet)
            expected = false
        }
    }

    /** Home wears a wallpaper of [c]'s colours; if its wall is off, only when it is to show [always]. */
    private fun show(c: PhotoColours, always: Boolean) {
        if (wallpaper.hasOverride) {
            onUnderneath?.invoke(c)
            return
        }
        val target = theme.tokens.withPhoto(c, show = always)
        theme.morphTo(target, spring())
        if (target.wallOn && hasEffects(target.wallFx)) wallpaper.userBitmap?.let { push(it, theme.derive(target)) }
    }

    /** Min was stopped while one of its own pictures was on the phone: the user's goes back. */
    fun recover() {
        if (prefs.getBoolean(KEY_MINE, false)) wallpaper.whenLoaded { if (!wallpaper.hasOverride) restoreUser(theme.theme) }
    }

    /** Puts on the photo kept as [name], in the look [targetTheme] has, on the phone too. */
    fun wear(name: String, targetTheme: Theme) = wallpaper.wear(name) {
        if (!wallpaper.hasOverride) wallpaper.userBitmap?.let { push(it, targetTheme, immediate = true) }
    }

    /**
     * Renders [bitmap] with [targetTheme]'s [WallFx] effects for the home screen
     * ([WallpaperManager.FLAG_SYSTEM]) and sets the clean un-effected [bitmap] on the lock screen
     * ([WallpaperManager.FLAG_LOCK]).
     * Debounced by default so rapid track skips or effect drags don't thrash [WallpaperManager], and long enough that
     * the work never lands while the photo is still pouring in.
     */
    fun push(bitmap: Bitmap, targetTheme: Theme, immediate: Boolean = false) {
        if (!mayWrite) return
        pendingPush?.let(main::removeCallbacks)
        val task = Runnable {
            pendingPush = null
            executePush(bitmap, targetTheme)
        }
        pendingPush = task
        if (immediate) main.post(task) else main.postDelayed(task, PUSH_DEBOUNCE_MS)
    }

    /**
     * Restores the user's saved non-music wallpaper to the phone's home screen (with effects if
     * enabled) and lock screen (clean raw photo, no effects).
     */
    fun restoreUser(targetTheme: Theme) {
        if (!mayWrite) return
        pendingPush?.let(main::removeCallbacks)
        pendingPush = null
        val user = wallpaper.userBitmap
        if (user != null && targetTheme.tokens.wallOn) {
            executePush(user, targetTheme)
            return
        }
        val gen = begin()
        writer.execute {
            if (gen != pushGen) return@execute
            val id = try {
                wallpaper.open()?.use { manager.setStream(it, null, true, WallpaperManager.FLAG_SYSTEM) }
                wallpaper.open()?.use { manager.setStream(it, null, true, WallpaperManager.FLAG_LOCK) } ?: 0
            } catch (e: IOException) {
                Log.w(TAG, "couldn't restore user wallpaper", e)
                0
            } catch (e: SecurityException) {
                Log.w(TAG, "not allowed to restore user wallpaper", e)
                0
            }
            finishPush(gen, id, override = false)
        }
    }

    private fun executePush(bitmap: Bitmap, targetTheme: Theme) {
        val metrics = context.resources.displayMetrics
        // Upright, however the phone is held.
        val w = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)
        val h = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)
        val density = metrics.density
        // Album-art override is active only while Music Mode drives the wallpaper.
        val vignette = wallpaper.hasOverride
        val gen = begin()
        writer.execute {
            if (gen != pushGen) return@execute
            val rendered = bake(bitmap, targetTheme, w, h, density)
            val lock = bakeLock(bitmap, w, h, density, vignette)
            val id = try {
                val homeId = manager.setBitmap(rendered, null, true, WallpaperManager.FLAG_SYSTEM)
                manager.setBitmap(lock, null, true, WallpaperManager.FLAG_LOCK)
                homeId
            } catch (e: IOException) {
                Log.w(TAG, "couldn't set wallpaper", e)
                0
            } catch (e: SecurityException) {
                Log.w(TAG, "not allowed to set wallpaper", e)
                0
            } finally {
                if (rendered !== bitmap) rendered.recycle()
                if (lock !== bitmap) lock.recycle()
            }
            finishPush(gen, id, override = vignette)
        }
    }

    /** From here until [finishPush] what is on the phone is min's own doing, even if min is stopped in between. */
    private fun begin(): Int {
        pushing = true
        prefs.edit().putBoolean(KEY_MINE, true).putBoolean(KEY_HALFWAY, true).apply()
        return ++pushGen
    }

    /** [id] is on the phone now (0: it couldn't be set, so what was there still is); an [override] stays min's own until the user's is back. */
    private fun finishPush(gen: Int, id: Int, override: Boolean) {
        if (id > 0) lastPushedId = id
        main.post {
            if (gen != pushGen) return@post
            prefs.edit().putInt(KEY, manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)).putBoolean(KEY_MINE, override).putBoolean(KEY_HALFWAY, false).apply()
            pushing = false
        }
    }

    /**
     * The lock screen's picture, cropped to the screen. The user's own is left as it is. An album cover
     * ([isCover]) is made to be read on: softened when it is small, so it never pixelates, darkened a
     * little, its edges more.
     */
    private fun bakeLock(photo: Bitmap, w: Int, h: Int, density: Float, isCover: Boolean): Bitmap {
        val soft = if (isCover && photo.width < w * LOW_RES_SHARE) LOCK_BLUR_DP * density else 0f
        try {
            val reader = ImageReader.newInstance(
                w, h, PixelFormat.RGBA_8888, 1,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
            )
            val renderer = HardwareRenderer()
            val root = RenderNode(BAKE_LOCK_NODE)
            try {
                val node = RenderNode(BAKE_LOCK_PHOTO)
                val crop = android.graphics.Matrix()
                val s = maxOf(w / photo.width.toFloat(), h / photo.height.toFloat())
                crop.setScale(s, s)
                crop.postTranslate((w - photo.width * s) / 2f, (h - photo.height * s) / 2f)
                node.setPosition(0, 0, w, h)
                val nc = node.beginRecording()
                nc.drawBitmap(photo, crop, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                node.endRecording()
                if (soft > 0f) {
                    node.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(soft, soft, android.graphics.Shader.TileMode.CLAMP))
                }

                root.setPosition(0, 0, w, h)
                val canvas = root.beginRecording()
                canvas.drawRenderNode(node)
                if (isCover) {
                    canvas.drawColor(Theme.withAlpha(android.graphics.Color.BLACK, LOCK_DARKEN_ALPHA))
                    drawVignette(canvas, w, h)
                }
                root.endRecording()

                renderer.setSurface(reader.surface)
                renderer.setContentRoot(root)
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                reader.acquireNextImage()?.use { image ->
                    image.hardwareBuffer?.use { buf ->
                        val hw = Bitmap.wrapHardwareBuffer(buf, ColorSpace.get(ColorSpace.Named.SRGB))
                        if (hw != null) {
                            val copy = hw.copy(Bitmap.Config.ARGB_8888, false)
                            hw.recycle()
                            if (copy != null) return copy
                        }
                    }
                }
            } finally {
                renderer.destroy()
                reader.close()
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "gpu lock bake failed, using software fallback", e)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val crop = android.graphics.Matrix()
        val s = maxOf(w / photo.width.toFloat(), h / photo.height.toFloat())
        crop.setScale(s, s)
        crop.postTranslate((w - photo.width * s) / 2f, (h - photo.height * s) / 2f)
        c.drawBitmap(photo, crop, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        if (isCover) {
            c.drawColor(Theme.withAlpha(android.graphics.Color.BLACK, LOCK_DARKEN_ALPHA))
            drawVignette(c, w, h)
        }
        return out
    }

    /** Elliptical darkening toward the lock screen edges and corners. */
    private fun drawVignette(canvas: Canvas, w: Int, h: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(
            0f, 0f, VIGNETTE_RADIUS,
            intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, Theme.withAlpha(android.graphics.Color.BLACK, LOCK_VIGNETTE_ALPHA)),
            floatArrayOf(0f, VIGNETTE_START, 1f), Shader.TileMode.CLAMP,
        )
        val save = canvas.save()
        canvas.translate(w / 2f, h / 2f)
        canvas.scale(w / 2f, h / 2f)
        canvas.drawRect(-1f, -1f, 1f, 1f, paint)
        canvas.restoreToCount(save)
    }

    /** Bakes [WallPainter] (blur, mono, dreamy, glass, tint, dark, grain) off-screen via GPU, with software fallback. */
    private fun bake(photo: Bitmap, targetTheme: Theme, w: Int, h: Int, density: Float): Bitmap {
        try {
            val reader = ImageReader.newInstance(
                w, h, PixelFormat.RGBA_8888, 1,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
            )
            val renderer = HardwareRenderer()
            val root = RenderNode(BAKE_NODE)
            try {
                val painter = WallPainter(density)
                painter.setPhoto(photo, w, h)
                painter.applyTheme(targetTheme)
                root.setPosition(0, 0, w, h)
                val canvas = root.beginRecording()
                painter.draw(canvas)
                root.endRecording()

                renderer.setSurface(reader.surface)
                renderer.setContentRoot(root)
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()

                val image = reader.acquireNextImage()
                if (image != null) {
                    try {
                        val buf = image.hardwareBuffer
                        if (buf != null) {
                            try {
                                val hw = Bitmap.wrapHardwareBuffer(buf, ColorSpace.get(ColorSpace.Named.SRGB))
                                if (hw != null) {
                                    val copy = hw.copy(Bitmap.Config.ARGB_8888, false)
                                    hw.recycle()
                                    if (copy != null) return copy
                                }
                            } finally {
                                buf.close()
                            }
                        }
                    } finally {
                        image.close()
                    }
                }
            } finally {
                renderer.destroy()
                reader.close()
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "gpu wallpaper bake failed, using software fallback", e)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val painter = WallPainter(density)
        painter.setPhoto(photo, w, h)
        painter.applyTheme(targetTheme)
        painter.draw(Canvas(out))
        return out
    }

    /** The phone's home-screen wallpaper, decoded (null: a built-in one, or min may not read it). */
    private fun read(): Bitmap? = try {
        manager.getWallpaperFile(WallpaperManager.FLAG_SYSTEM)?.let { pfd ->
            val bytes = ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
            wallpaper.decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
        }
    } catch (e: SecurityException) {
        Log.i(TAG, "can't read the phone's wallpaper without all-files access", e)
        null
    } catch (e: IOException) {
        Log.w(TAG, "couldn't read the phone's wallpaper", e)
        null
    }

    private fun visualKey(t: Tokens) = VisualKey(t.wallOn, t.wallFx, if (t.wallFx.tint > 0f) t.hue else 0f)

    private fun hasEffects(fx: WallFx) = WallEffect.entries.any { fx[it] > 0f }

    internal companion object {
        /**
         * Whether the wallpaper with this [id] was put there by the user since min last looked: it is not
         * the one min knew of ([known]; null: min never looked), nor the one min itself put up ([own]).
         */
        fun isUsers(id: Int, known: Int?, own: Int) = known != null && id != known && (id <= 0 || id != own)

        /** The id of the phone's wallpaper min last took or set. */
        private const val KEY = "wallpaper_id"

        /** Whether what is on the phone was put there by min and isn't the user's own. */
        private const val KEY_MINE = "wallpaper_mine"

        /** Whether min was in the middle of putting one of its own there. */
        private const val KEY_HALFWAY = "wallpaper_halfway"
        private const val BAKE_NODE = "wall-bake"
        private const val BAKE_LOCK_NODE = "wall-lock-bake"
        private const val BAKE_LOCK_PHOTO = "wall-lock-photo"
        private const val LOW_RES_SHARE = 0.85f
        private const val LOCK_BLUR_DP = 10f
        private const val LOCK_DARKEN_ALPHA = 0.28f
        private const val LOCK_VIGNETTE_ALPHA = 0.95f
        private const val VIGNETTE_START = 0.10f
        private const val VIGNETTE_RADIUS = 1.4142135f
        private const val PUSH_DEBOUNCE_MS = 1500L
        private const val TAG = "min/wallsync"
    }
}
