package dev.bhavyam.min.ui.common

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.max

/** A picture cropped to fill its bounds, its corners rounded by [radius]. */
class ThumbDrawable(bitmap: Bitmap) : Drawable() {

    var radius = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    private val crop = Matrix()
    private val box = RectF()
    private val w = bitmap.width
    private val h = bitmap.height

    override fun onBoundsChange(bounds: Rect) {
        box.set(bounds)
        val s = max(bounds.width() / w.toFloat(), bounds.height() / h.toFloat())
        crop.setScale(s, s)
        crop.postTranslate(bounds.left + (bounds.width() - w * s) / 2f, bounds.top + (bounds.height() - h * s) / 2f)
        paint.shader.setLocalMatrix(crop)
    }

    override fun draw(canvas: Canvas) = canvas.drawRoundRect(box, radius, radius, paint)

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
