package dev.bhavyam.min.ui.home

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.view.View

/**
 * The surface of the bottom dock: one shape with rounded top corners that runs flush to the screen's
 * left, right and bottom edges. Home draws it, not the player, so that when home slides up for the
 * widgets page the same shape simply grows downwards ([bottom] follows the scroll): the page is the
 * dock's own body, not a second sheet beside it.
 *
 * A solid colour fills it as is; a blurred dock first draws the wallpaper again, blurred, inside it.
 */
class DockBackdrop(private val density: Float) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val radii = FloatArray(RADII)
    private val frosted = RenderNode(NODE)
    private var blurRadius = -1f

    /**
     * Draws the dock over [rect] (home's coordinates, scrolled with home), its top corners [radius] px
     * round and its bottom ones [below], in [color]. With [blur] the [wall] shows through, blurred, under
     * that colour; [scroll] is how far home is slid up, as the wallpaper itself stays on the screen.
     * [alpha] fades the whole dock (home's arrival).
     */
    fun draw(
        canvas: Canvas, wall: View, rect: RectF, radius: Float, below: Float,
        color: Int, blur: Boolean, alpha: Float, scroll: Float,
    ) {
        if (rect.isEmpty) return
        val most = rect.height() / 2f
        for (i in 0 until RADII) radii[i] = minOf(if (i < TOP) radius else below, most)
        path.rewind()
        path.addRoundRect(rect, radii, Path.Direction.CW)

        val fade = alpha.coerceIn(0f, 1f)
        val save = if (fade < FULL) canvas.saveLayerAlpha(rect, (fade * OPAQUE).toInt()) else canvas.save()
        val frost = blur && canvas.isHardwareAccelerated && wall.width > 0 && wall.height > 0
        if (frost) {
            record(wall)
            val inner = canvas.save()
            canvas.clipPath(path)
            canvas.translate(0f, scroll)
            canvas.drawRenderNode(frosted)
            canvas.restoreToCount(inner)
        }
        // Without a wallpaper behind it a blurred dock would show nothing but its tint: make it solid then.
        val shown = blur && !frost || blur && wall.visibility != View.VISIBLE
        fill.color = if (shown) (color and RGB) or SOLID_ALPHA else color
        canvas.drawPath(path, fill)
        canvas.restoreToCount(save)
    }

    /** The wallpaper as it looks right now, blurred, kept in a render node the size of the screen. */
    private fun record(wall: View) {
        val w = wall.width
        val h = wall.height
        val radius = BLUR_DP * density
        if (radius != blurRadius) {
            blurRadius = radius
            frosted.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.MIRROR))
        }
        frosted.setPosition(0, 0, w, h)
        val canvas = frosted.beginRecording(w, h)
        wall.draw(canvas)
        frosted.endRecording()
    }

    private companion object {
        const val NODE = "dock-frost"

        /** Two numbers a corner, the top two corners first. */
        const val RADII = 8
        const val TOP = 4
        const val BLUR_DP = 26f
        const val FULL = 0.99f
        const val OPAQUE = 255
        const val RGB = 0x00FFFFFF
        const val SOLID_ALPHA = 0xF2 shl 24
    }
}
