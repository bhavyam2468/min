package dev.bhavyam.min.ui.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import dev.bhavyam.min.ui.common.ThumbDrawable
import kotlin.math.min

/**
 * A photo shown whole in a result, never cropped: as wide as the row allows, its height following
 * its own shape, no taller than [maxHeight], its corners rounded by [radius].
 */
class WholePhoto(context: Context) : View(context) {

    var maxHeight = 0
    var radius = 0f
        set(value) {
            field = value
            picture?.radius = value
            invalidate()
        }

    /** Currently shown bitmap, so [dev.bhavyam.min.ui.viewer.PhotoViewer] can rise out of it immediately. */
    internal var bitmap: Bitmap? = null
        private set

    private var picture: ThumbDrawable? = null
    private var aspect = 1f

    /** Shows [bitmap] (null: nothing yet, and it takes no room). */
    fun show(bitmap: Bitmap?) {
        this.bitmap = bitmap
        picture = bitmap?.let { ThumbDrawable(it).apply { radius = this@WholePhoto.radius } }
        aspect = if (bitmap == null) 1f else bitmap.width / bitmap.height.toFloat()
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (picture == null) return setMeasuredDimension(0, 0)
        val room = MeasureSpec.getSize(widthMeasureSpec)
        val w = min(room.toFloat(), maxHeight * aspect)
        setMeasuredDimension(w.toInt(), (w / aspect).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        picture?.setBounds(0, 0, w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val p = picture ?: return
        if (p.bounds.width() != width) p.setBounds(0, 0, width, height)
        p.draw(canvas)
    }
}
