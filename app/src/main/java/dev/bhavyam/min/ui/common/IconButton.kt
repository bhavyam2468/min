package dev.bhavyam.min.ui.common

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import kotlin.math.abs

/**
 * An icon-only button (back arrows, the bar's send): its highlight has the surfaces' corner, or,
 * inside a bar, one parallel to the bar's, and the glyph gives slightly with the background on press.
 */
@SuppressLint("ViewConstructor")
class IconButton(
    context: Context,
    icon: Icons.Icon,
    private val settings: SettingsStore,
    description: String,
    private val inBar: Boolean = false,
) : IconView(context, icon, Globals.Space.ICON_BUTTON, muted = false) {

    private val press = PressDrawable(settings)
    private var glyphScale = 1f
    private val give = Spring(PRECISION) {
        glyphScale = it
        invalidate()
    }.also { it.snapTo(1f) }

    init {
        background = press
        contentDescription = description
        isClickable = true
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        give.animateTo(if (pressed) PRESSED_SCALE else 1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    override fun jumpDrawablesToCurrentState() {
        super.jumpDrawablesToCurrentState()
        give.snapTo(if (isPressed) PRESSED_SCALE else 1f)
    }

    override fun onDraw(canvas: Canvas) {
        if (abs(glyphScale - 1f) < SCALE_EPSILON) {
            super.onDraw(canvas)
            return
        }
        val save = canvas.save()
        canvas.scale(glyphScale, glyphScale, width / 2f, height / 2f)
        super.onDraw(canvas)
        canvas.restoreToCount(save)
    }

    override fun applyTheme(theme: Theme) {
        super.applyTheme(theme)
        press.color = theme.pressed
        press.inset = if (inBar) theme.dp(Globals.Space.BAR_BUTTON_INSET) else 0f
        press.radius = theme.radiusInside(press.inset)
    }

    private companion object {
        const val PRECISION = 0.0005f

        /** Subtle glyph compression while pressed, synced to the press highlight. */
        const val PRESSED_SCALE = 0.90f

        /** Below this delta from 1, skip canvas scale completely at rest. */
        const val SCALE_EPSILON = 0.0005f
    }
}
