package dev.bhavyam.min.ui.home

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.Wallpaper
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * How one photo behind home gives way to the next: the new one pours in from the side it comes from
 * (the next song from the right, the one before from the left) as a wide, soft-edged arc, still
 * drifting to its place as it opens, while the old one is carried off the other way and falls back a
 * little. Drawn beneath the wallpaper's effects, so glass stays put and bends what moves behind it.
 *
 * A photo that arrives while others are still on their way pours in over them: every one keeps its own
 * motion, so skipping through songs never jumps. [onFrame] runs on every frame something moves.
 */
class PhotoFlow(private val onFrame: () -> Unit) {

    /** One photo, [come] 0 … 1 of the way in from [side] (1 right, -1 left). */
    private inner class Sheet(var photo: Bitmap, val side: Float) {
        val come = Spring(PRECISION) { onFrame() }.also { it.onRest = ::settle }
    }

    private val sheets = ArrayList<Sheet>()
    private val place = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val arc = RadialGradient(0f, 0f, 1f, IntArray(STOPS + 1) { fade(it) }, FloatArray(STOPS + 1) { 1f - SOFT + SOFT * it / STOPS }, Shader.TileMode.CLAMP)
    private val arcPaint = Paint().apply {
        shader = arc
        blendMode = BlendMode.DST_IN
    }

    /** Shows [photo] at once (null: nothing). */
    fun set(photo: Bitmap?) {
        clear(sheets.size)
        if (photo != null) sheets += Sheet(photo, 0f).also { it.come.snapTo(1f) }
    }

    /** Brings [photo] in over what shows now; a sharper copy of the newest one ([Wallpaper.Turn.Same]) just takes its place. */
    fun turn(photo: Bitmap, turn: Wallpaper.Turn, spec: SpringSpec) {
        val newest = sheets.lastOrNull() ?: return set(photo)
        if (turn == Wallpaper.Turn.Same) {
            newest.photo = photo
            return
        }
        if (sheets.size == MOST) clear(1)
        val next = Sheet(photo, if (turn == Wallpaper.Turn.Previous) -1f else 1f)
        sheets += next
        next.come.animateTo(1f, spec)
    }

    /** Whatever lies under a photo that is all the way in can't be seen any more. */
    private fun settle() {
        val top = sheets.indexOfLast { !it.come.isRunning }
        if (top > 0) clear(top)
        onFrame()
    }

    /** Drops the lowest [n]. */
    private fun clear(n: Int) {
        repeat(n) { sheets.removeAt(0).come.apply { onRest = null; if (isRunning) stop() } }
    }

    fun draw(canvas: Canvas, w: Float, h: Float) {
        for (i in sheets.indices) {
            val sheet = sheets[i]
            val away = 1f - sheet.come.value
            val over = sheets.getOrNull(i + 1)
            val gone = over?.come?.value ?: 0f
            val shift = (sheet.side * away * ENTER - (over?.side ?: 0f) * gone * LEAVE) * w
            val zoom = max(1f, 1f + away * ENTER_ZOOM + gone * LEAVE_ZOOM)
            if (i == 0) {
                drawPhoto(canvas, sheet.photo, shift, zoom, w, h)
                continue
            }
            val save = canvas.saveLayer(null, null)
            drawPhoto(canvas, sheet.photo, shift, zoom, w, h)
            val x = if (sheet.side > 0f) w * (1f + OUTSIDE) else -w * OUTSIDE
            val y = h * FROM_Y
            // Far enough that, once in, even its soft edge is past the farthest corner.
            val r = max(sheet.come.value * hypot(w * (1f + OUTSIDE), max(y, h - y)) / (1f - SOFT), 1f)
            place.setScale(r, r)
            place.postTranslate(x, y)
            arc.setLocalMatrix(place)
            canvas.drawPaint(arcPaint)
            canvas.restoreToCount(save)
        }
    }

    /** [photo] filling [w] × [h], [shift] px aside: seen through what the crop hid at its sides, or larger where it hid too little. */
    private fun drawPhoto(canvas: Canvas, photo: Bitmap, shift: Float, zoom: Float, w: Float, h: Float) {
        val fill = max(w / photo.width, h / photo.height)
        val s = max(fill * zoom, (w + 2f * abs(shift)) / photo.width)
        place.setScale(s, s)
        place.postTranslate((w - photo.width * s) / 2f + shift, (h - photo.height * s) / 2f)
        canvas.drawBitmap(photo, place, paint)
    }

    private companion object {
        const val PRECISION = 0.0005f

        /** Photos on their way at once; one more and the oldest goes. */
        const val MOST = 5

        /** How far (in screen widths) a photo still drifts as it comes in, and as it is carried off; and how much larger it is meanwhile. */
        const val ENTER = 0.42f
        const val LEAVE = 0.3f
        const val ENTER_ZOOM = 0.12f
        const val LEAVE_ZOOM = 0.08f

        /** The arc's middle: this far outside the side it opens from, this far down. */
        const val OUTSIDE = 0.35f
        const val FROM_Y = 0.55f

        /** The share of the arc's radius its edge melts over, and the steps that melt is smoothed in. */
        const val SOFT = 0.55f
        const val STOPS = 8

        /** How much of the photo shows at step [i] of the melt: eased at both ends, so the edge has no line to it. */
        fun fade(i: Int): Int {
            val t = i / STOPS.toFloat()
            return Theme.withAlpha(Color.BLACK, 1f - t * t * (3f - 2f * t))
        }
    }
}
