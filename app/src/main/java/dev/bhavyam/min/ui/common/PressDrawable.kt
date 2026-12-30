package dev.bhavyam.min.ui.common

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import kotlin.math.hypot

/**
 * A rounded press light that blooms out from under the finger ([setHotspot]), tracks it while
 * held, and fades from where it let go — clipped cleanly inside the rounded shape with no layers
 * or per-frame allocations. At rest it draws nothing.
 */
class PressDrawable(private val settings: SettingsStore) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clipPath = Path()
    private val shaderMatrix = Matrix()
    private var shader: RadialGradient? = null
    private var clipDirty = true

    private var pressed = false
    private var hasHotspot = false
    private var hotX = 0f
    private var hotY = 0f
    private var level = 0f
    private var radiusProgress = 0f

    private val presence = Spring(PRECISION) { level = it; invalidateSelf() }
    private val spread = Spring(PRECISION) { radiusProgress = it; invalidateSelf() }

    var radius = 0f
        set(value) {
            if (field == value) return
            field = value
            clipDirty = true
            invalidateSelf()
        }

    var color = 0
        set(value) {
            if (field == value) return
            field = value
            shader = buildShader(value)
            invalidateSelf()
        }

    /** How far inside its bounds it is drawn (px): a button in a bar keeps its highlight off the bar's edge. */
    var inset = 0f
        set(value) {
            if (field == value) return
            field = value
            clipDirty = true
            invalidateSelf()
        }

    override fun isStateful() = true

    override fun setHotspot(x: Float, y: Float) {
        hotX = x
        hotY = y
        hasHotspot = true
        if (pressed && level > 0f) invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        clipDirty = true
    }

    override fun onStateChange(state: IntArray): Boolean {
        val next = state.contains(android.R.attr.state_pressed)
        if (next == pressed) return false
        pressed = next
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        if (next) {
            if (!hasHotspot) {
                ensureClip()
                hotX = rect.centerX()
                hotY = rect.centerY()
            }
            if (level <= IDLE_LEVEL) spread.snapTo(0f)
            presence.animateTo(1f, spec)
            spread.animateTo(1f, spec)
        } else {
            // Clamp positive velocity on release so an early scroll-cancel never flashes brighter.
            presence.animateTo(0f, spec, startVelocity = minOf(presence.velocity, 0f))
            spread.animateTo(1f, spec)
        }
        return false
    }

    override fun jumpToCurrentState() {
        pressed = state.contains(android.R.attr.state_pressed)
        val v = if (pressed) 1f else 0f
        presence.snapTo(v)
        spread.snapTo(v)
        if (!pressed) hasHotspot = false
    }

    override fun draw(canvas: Canvas) {
        val alphaShare = level.coerceIn(0f, 1f)
        if (alphaShare <= 0f) return
        val baseAlpha = Color.alpha(color)
        if (baseAlpha == 0) return
        ensureClip()
        if (rect.isEmpty) return
        val s = shader ?: return

        val cx = if (hasHotspot) hotX.coerceIn(rect.left, rect.right) else rect.centerX()
        val cy = if (hasHotspot) hotY.coerceIn(rect.top, rect.bottom) else rect.centerY()
        val maxCorner = furthestCorner(cx, cy, rect.left, rect.top, rect.right, rect.bottom)
        val rad = spreadRadius(maxCorner, radiusProgress)
        if (rad <= 0f) return

        shaderMatrix.setScale(rad, rad)
        shaderMatrix.postTranslate(cx, cy)
        s.setLocalMatrix(shaderMatrix)
        paint.shader = s
        paint.alpha = (baseAlpha * alphaShare).toInt()

        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(rect, paint)
        canvas.restoreToCount(save)
    }

    private fun ensureClip() {
        if (!clipDirty) return
        clipDirty = false
        rect.set(bounds)
        rect.inset(inset, inset)
        clipPath.rewind()
        if (!rect.isEmpty) {
            val r = radius.coerceAtMost(minOf(rect.width(), rect.height()) / 2f).coerceAtLeast(0f)
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW)
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val PRECISION = 0.002f

        /** Below this level, a new press starts its spread fresh from under the finger. */
        private const val IDLE_LEVEL = 0.05f

        /** Initial pool radius as a share of the furthest corner, so even quick taps register cleanly. */
        private const val MIN_SPREAD = 0.30f

        /** Final radius multiplier past the furthest corner so the soft radial edge fills the shape evenly. */
        private const val MAX_SPREAD = 1.45f

        /** Soft under-glass radial falloff stops. */
        private val STOPS = floatArrayOf(0f, 0.55f, 0.85f, 1f)

        /** Relative alpha profile at each stop (full 8-bit precision, scaled by [color]'s alpha at draw time). */
        private val STOP_ALPHAS = intArrayOf(255, 224, 128, 0)

        /** Distance from ([x], [y]) to the furthest corner of the rectangle. */
        internal fun furthestCorner(x: Float, y: Float, left: Float, top: Float, right: Float, bottom: Float): Float {
            val dx = maxOf(x - left, right - x).coerceAtLeast(0f)
            val dy = maxOf(y - top, bottom - y).coerceAtLeast(0f)
            return hypot(dx, dy)
        }

        /** Current light radius (px) for [spread] (0 … 1) and [maxCorner] distance. */
        internal fun spreadRadius(maxCorner: Float, spread: Float): Float {
            if (maxCorner <= 0f) return 0f
            val clamped = spread.coerceIn(0f, 1.25f)
            return maxCorner * (MIN_SPREAD + (MAX_SPREAD - MIN_SPREAD) * clamped)
        }

        private fun buildShader(color: Int): RadialGradient {
            val rgb = color and 0x00FFFFFF
            val colors = IntArray(STOP_ALPHAS.size) { i -> (STOP_ALPHAS[i] shl 24) or rgb }
            return RadialGradient(0f, 0f, 1f, colors, STOPS, Shader.TileMode.CLAMP)
        }
    }
}
