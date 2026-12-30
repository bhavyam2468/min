package dev.bhavyam.min.theme

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import dev.bhavyam.min.Globals
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Paints the wallpaper in the tokens' effects, all mixed: the photo, cropped to fill, recorded once
 * into a render node that carries blur, mono, the dreamy glow and the glass (whose frost is the blur
 * and whose colour bleed is the dream); then tint, darkness and
 * grain drawn over it. With no photo to draw (a live wallpaper showing through) only the darkness is
 * drawn. The effect chain is rebuilt only when an amount crosses one of [STEPS] steps, so gliding
 * an amount allocates a little per step, never per frame.
 */
class WallPainter(density: Float) {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val crop = Matrix()
    private val photo = RenderNode(NODE)
    private val maxBlur = Globals.Space.WALL_BLUR * density
    private val steps = IntArray(WallEffect.entries.size)
    private val gpu = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private val grainShader = if (gpu) RuntimeShader(WallShaders.GRAIN) else null
    private val grainPaint = Paint().apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) shader = grainShader
        blendMode = BlendMode.SOFT_LIGHT
    }
    private var dark = 0
    private var tint = 0
    private var bitmap: Bitmap? = null
    private var width = 0
    private var height = 0

    /** Whether there is a wallpaper to paint at all (off: home shows its background colour). */
    var isOn = false
        private set

    /** Paints [b] over a [w] × [h] area (null: nothing to paint). */
    fun setPhoto(b: Bitmap?, w: Int, h: Int) {
        bitmap = b
        width = w
        height = h
        record()
        photo.setRenderEffect(effect())
    }

    /** Records what [film] draws in the photo's place, under the same effects (the photo giving way to another). */
    fun repaint(film: (Canvas) -> Unit) {
        if (bitmap == null || width == 0 || height == 0) return
        film(photo.beginRecording())
        photo.endRecording()
    }

    fun applyTheme(theme: Theme) {
        val t = theme.tokens
        val fx = t.wallFx
        isOn = t.wallOn
        dark = Theme.withAlpha(Color.BLACK, fx.dark * WallFx.DARK_MAX)
        tint = Oklch.toArgb(TINT_LIGHT, TINT_CHROMA, t.hue, fx.tint * TINT_MAX)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val g = fx.grain * GRAIN_MAX
            grainShader?.setFloatUniform(GRAIN_AMOUNT, g)
            grainPaint.shader = grainShader
        }
        var changed = false
        for (e in WallEffect.entries) {
            val s = (fx[e] * STEPS).roundToInt()
            if (s != steps[e.ordinal]) {
                steps[e.ordinal] = s
                changed = true
            }
        }
        if (changed) photo.setRenderEffect(effect())
    }

    fun draw(canvas: Canvas) {
        val b = bitmap
        if (b == null) {
            canvas.drawColor(dark)
            return
        }
        if (!photo.hasDisplayList()) record()
        // A software canvas (a picture of home) can't draw a render node: the photo goes in plain.
        val gpuCanvas = canvas.isHardwareAccelerated
        if (gpuCanvas) canvas.drawRenderNode(photo) else canvas.drawBitmap(b, crop, paint)
        if (Color.alpha(tint) > 0) canvas.drawColor(tint, BlendMode.COLOR)
        if (Color.alpha(dark) > 0) canvas.drawColor(dark)
        if (gpuCanvas && grainShader != null && steps[WallEffect.Grain.ordinal] > 0) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grainPaint)
    }

    private fun amount(e: WallEffect) = steps[e.ordinal] / STEPS.toFloat()

    /** Blur, then mono, then the glow over that, then the glass over all of it (null: the photo as it is). */
    private fun effect(): RenderEffect? {
        var e: RenderEffect? = null
        val blur = amount(WallEffect.Blur) * maxBlur
        if (blur > 0f) e = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        val mono = amount(WallEffect.Mono)
        if (mono > 0f) e = colours(ColorMatrix().apply { setSaturation(1f - mono) }, e)
        val dreamy = amount(WallEffect.Dreamy)
        if (dreamy > 0f) {
            val base = e ?: RenderEffect.createOffsetEffect(0f, 0f)
            val wide = RenderEffect.createBlurEffect(maxBlur * GLOW_SPREAD, maxBlur * GLOW_SPREAD, base, Shader.TileMode.CLAMP)
            val k = dreamy * GLOW_MAX
            val bloom = ColorMatrix().apply {
                setSaturation(1f + dreamy * GLOW_SATURATION)
                postConcat(ColorMatrix().apply { setScale(k, k, k, 1f) })
            }
            e = RenderEffect.createBlendModeEffect(base, colours(bloom, wide), BlendMode.SCREEN)
        }
        val glass = amount(WallEffect.Glass)
        if (gpu && glass > 0f && width > 0) {
            val shader = RuntimeShader(WallShaders.GLASS).apply {
                setFloatUniform("rib", width / WallFx.reeds(glass).toFloat())
                setFloatUniform("gloss", 1f - amount(WallEffect.Blur))
                setFloatUniform("bleed", dreamy)
                setFloatUniform("size", width.toFloat(), height.toFloat())
            }
            val lens = RenderEffect.createRuntimeShaderEffect(shader, WallShaders.CONTENT)
            e = if (e == null) lens else RenderEffect.createChainEffect(lens, e)
        }
        return e
    }

    private fun colours(m: ColorMatrix, input: RenderEffect?): RenderEffect =
        if (input == null) RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(m))
        else RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(m), input)

    /** Scales the photo to cover the area, centres it, and records it. */
    private fun record() {
        val b = bitmap ?: return
        if (width == 0 || height == 0) return
        val s = max(width / b.width.toFloat(), height / b.height.toFloat())
        crop.setScale(s, s)
        crop.postTranslate((width - b.width * s) / 2f, (height - b.height * s) / 2f)
        photo.setPosition(0, 0, width, height)
        val c = photo.beginRecording()
        c.drawBitmap(b, crop, paint)
        photo.endRecording()
    }

    private companion object {
        const val NODE = "wallpaper"
        const val GRAIN_AMOUNT = "amount"

        /** Steps from none to full for each effect: finer than the eye can tell apart while gliding. */
        const val STEPS = 24

        /** The glow: its blur this many times the widest blur, as bright as this at full, and this much more vivid. */
        const val GLOW_SPREAD = 1.5f
        const val GLOW_MAX = 0.7f
        const val GLOW_SATURATION = 0.3f

        /** Full tint: a colour of the palette's hue this light and vivid (OKLCH), laid on this strongly. */
        const val TINT_LIGHT = 0.6f
        const val TINT_CHROMA = 0.15f
        const val TINT_MAX = 0.8f

        /** Grain at full: how strongly it blends over light and dark wallpapers. */
        const val GRAIN_MAX = 0.55f

    }
}
