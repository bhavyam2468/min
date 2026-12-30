package dev.bhavyam.min.ui.common

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.View

/**
 * Takes [view] out of focus, up to a blur of [radius] px, its colours growing up to [saturation]
 * times as strong as they run together. In small steps whose effects are made once: a frame never allocates.
 */
class Defocus(private val view: View, radius: Float, saturation: Float = 1f) {

    private val effects = Array(STEPS + 1) { i ->
        val p = i / STEPS.toFloat()
        val r = radius * p
        when {
            i == 0 -> null
            saturation == 1f -> RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
            else -> {
                val colours = ColorMatrix().apply { setSaturation(1f + (saturation - 1f) * p) }
                RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(colours), RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
            }
        }
    }
    private var shown = 0

    /** [p]: 0 in focus … 1 all the way out. */
    fun set(p: Float) {
        val i = (p.coerceIn(0f, 1f) * STEPS + HALF).toInt()
        if (i == shown) return
        shown = i
        view.setRenderEffect(effects[i])
    }

    private companion object {
        /** Finer than the eye can tell apart mid-motion. */
        const val STEPS = 24
        const val HALF = 0.5f
    }
}
