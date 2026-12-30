package dev.bhavyam.min.ui.common

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import dev.bhavyam.min.Globals
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.ButtonVariant
import dev.bhavyam.min.theme.Theme

/**
 * Token Studio's button component as a drawable: one shape, the [ButtonVariant] looks, in
 * the theme's button colours. Plain and ghost draw nothing at rest (the press highlight shows on touch).
 * When given [settings], it also carries a hotspot-aware [PressDrawable] clipped to the same shape.
 */
class ButtonDrawable(settings: SettingsStore? = null) : Drawable(), Drawable.Callback {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val press = settings?.let { PressDrawable(it).also { d -> d.callback = this } }
    private var variant = ButtonVariant.Plain
    private var radius = 0f

    /** Text and icon colour on top of this button. */
    var foreground = 0
        private set

    fun style(theme: Theme, variant: ButtonVariant, radius: Float) {
        this.variant = variant
        this.radius = radius
        val colours = theme.buttons
        foreground = when (variant) {
            ButtonVariant.Plain -> theme.text
            ButtonVariant.Muted -> theme.muted
            ButtonVariant.Solid -> theme.argb(colours.on(colours.solid))
            ButtonVariant.Soft -> theme.argb(colours.on(colours.soft))
            ButtonVariant.Outline, ButtonVariant.Ghost -> theme.argb(colours.line)
        }
        fill.color = when (variant) {
            ButtonVariant.Solid -> theme.argb(colours.solid)
            ButtonVariant.Soft -> theme.argb(colours.soft)
            else -> 0
        }
        outline.color = theme.argb(colours.line)
        outline.strokeWidth = theme.dp(OUTLINE_DP)
        press?.let {
            it.color = Theme.withAlpha(foreground, Globals.Alpha.PRESSED)
            it.radius = radius
        }
        invalidateSelf()
    }

    override fun isStateful() = press != null

    override fun onStateChange(state: IntArray): Boolean = press?.setState(state) ?: false

    override fun setHotspot(x: Float, y: Float) {
        press?.setHotspot(x, y)
    }

    override fun jumpToCurrentState() {
        press?.jumpToCurrentState()
    }

    override fun onBoundsChange(bounds: Rect) {
        press?.bounds = bounds
    }

    override fun draw(canvas: Canvas) {
        if (variant.hasShape) {
            rect.set(bounds)
            val r = radius.coerceAtMost(rect.height() / 2f)
            if (variant == ButtonVariant.Outline) {
                val inset = outline.strokeWidth / 2f
                rect.inset(inset, inset)
                canvas.drawRoundRect(rect, r - inset, r - inset, outline)
            } else {
                canvas.drawRoundRect(rect, r, r, fill)
            }
        }
        press?.draw(canvas)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        outline.colorFilter = colorFilter
        press?.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun invalidateDrawable(who: Drawable) = invalidateSelf()

    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = scheduleSelf(what, `when`)

    override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)

    private companion object {
        const val OUTLINE_DP = 2f
    }
}
