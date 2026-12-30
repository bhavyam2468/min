package dev.bhavyam.min.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import dev.bhavyam.min.apps.AppEntry
import dev.bhavyam.min.apps.AppIndex
import java.util.concurrent.Executor

/**
 * Apps' icons as one-colour shapes, all of one weight, ready to be painted in any colour: the
 * single-colour icon the app brings (Android 13), else the drawing found in its ordinary one
 * ([IconMask]). Made on [background], once per size, and kept; after an app changes the old shape
 * stays until the new one is there. Or, asked for as its [own], an app's icon just as it is.
 */
class AppIcons(private val apps: AppIndex, private val background: Executor, private val main: Handler) {

    /** [shape] is null when the icon has no drawing to be found: the app's first letter stands in. Its own icon is the whole picture. */
    class Icon(val shape: Bitmap?)

    private class Kept(val icon: Icon?, val generation: Int)

    private val kept = HashMap<String, Kept>()
    private var generation = 0

    init {
        apps.addListener { generation++ }
    }

    /** [app]'s icon at [size] px if it is known; whenever it isn't, or may have changed, [onReady] brings it. */
    fun get(app: AppEntry, size: Int, own: Boolean, onReady: (Icon) -> Unit): Icon? {
        val key = "${app.key}@$size" + if (own) OWN else ""
        val have = kept[key]
        if (have?.generation == generation) return have.icon
        val asked = generation
        kept[key] = Kept(have?.icon, asked)
        background.execute {
            val icon = Icon(apps.icon(app)?.let { if (own) AppPicture.of(it, size) else shape(it, size) })
            main.post {
                kept[key] = Kept(icon, asked)
                onReady(icon)
            }
        }
        return have?.icon
    }

    private fun shape(icon: Drawable, size: Int): Bitmap? {
        val mark = find(icon) ?: return null
        val pixels = IntArray(mark.alpha.size) { (mark.alpha[it] * OPAQUE).toInt() shl ALPHA_SHIFT }
        val whole = Bitmap.createBitmap(pixels, IconMask.SIDE, IconMask.SIDE, Bitmap.Config.ARGB_8888)
        val from = Rect(mark.left, mark.top, mark.right, mark.bottom)
        val s = size * mark.scale / maxOf(from.width(), from.height())
        val w = from.width() * s
        val h = from.height() * s
        val to = RectF((size - w) / 2f, (size - h) / 2f, (size + w) / 2f, (size + h) / 2f)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        Canvas(out).drawBitmap(whole, from, to, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        whole.recycle()
        return out
    }

    private fun find(icon: Drawable): IconMask.Mark? {
        if (icon !is AdaptiveIconDrawable) return IconMask.ofPicture(pixels(icon, bleed = false))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            icon.monochrome?.let { mono -> IconMask.ofShape(pixels(mono, bleed = true))?.let { return it } }
        }
        val ground = icon.background
        val drawing = icon.foreground
        val whole = pixels(ground, drawing, bleed = true)
        return IconMask.against(whole, pixels(ground, bleed = true)) ?: IconMask.ofPicture(whole)
    }

    /** [layers] drawn over each other; an adaptive icon's layers [bleed] a quarter past what is seen of them on each side. */
    private fun pixels(vararg layers: Drawable?, bleed: Boolean): IntArray {
        val side = IconMask.SIDE
        val out = if (bleed) side / BLEED_SHARE else 0
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for (layer in layers) {
            layer ?: continue
            layer.setBounds(-out, -out, side + out, side + out)
            layer.draw(canvas)
        }
        return IntArray(side * side).also {
            bitmap.getPixels(it, 0, side, 0, 0, side, side)
            bitmap.recycle()
        }
    }

    private companion object {
        const val OWN = "+"
        const val OPAQUE = 255
        const val ALPHA_SHIFT = 24
        const val BLEED_SHARE = 4
    }
}
