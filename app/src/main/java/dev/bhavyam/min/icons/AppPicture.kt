package dev.bhavyam.min.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable

/** An app's own icon in its own colours, as a full square: whoever shows it rounds it like everything else in min. */
object AppPicture {

    /** An adaptive icon's layers reach this share of its size past what is seen of them, on each side. */
    private const val BLEED_SHARE = 4

    fun of(icon: Drawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (icon is AdaptiveIconDrawable) {
            val out = size / BLEED_SHARE
            for (layer in arrayOf(icon.background, icon.foreground)) {
                layer ?: continue
                layer.setBounds(-out, -out, size + out, size + out)
                layer.draw(canvas)
            }
        } else {
            icon.setBounds(0, 0, size, size)
            icon.draw(canvas)
        }
        return bitmap
    }
}
