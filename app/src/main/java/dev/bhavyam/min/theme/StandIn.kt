package dev.bhavyam.min.theme

import android.app.WallpaperColors
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader

/**
 * In place of a wallpaper min has no picture of: its own colours, which Android tells anyone, run softly
 * into each other. Under blur or glass it passes for the wallpaper itself, so an effect can be seen before
 * the user has shown min theirs. It is never put on the phone.
 */
object StandIn {
    private const val WIDTH = 108
    private const val HEIGHT = 234

    /** A patch of colour: its middle and reach as shares of the height, and which of the wallpaper's colours it is. */
    private class Patch(val x: Float, val y: Float, val reach: Float, val colour: Int)

    private val PATCHES = listOf(Patch(0.42f, 0.2f, 0.42f, 1), Patch(0.02f, 0.62f, 0.4f, 2), Patch(0.4f, 0.86f, 0.36f, 1), Patch(0.1f, 0.05f, 0.24f, 2))

    fun of(colours: WallpaperColors): Bitmap {
        val main = colours.primaryColor.toArgb()
        val second = colours.secondaryColor?.toArgb() ?: main
        val all = intArrayOf(main, second, colours.tertiaryColor?.toArgb() ?: second)
        val picture = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(main)
        for (p in PATCHES) {
            paint.shader = RadialGradient(p.x * HEIGHT, p.y * HEIGHT, p.reach * HEIGHT, all[p.colour], all[p.colour] and Color.BLACK.inv(), Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
        }
        return picture
    }
}
