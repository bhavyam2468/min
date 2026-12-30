package dev.bhavyam.min.ui.common

import android.annotation.SuppressLint
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.theme.Theme

/** Size (a [Globals.Type] multiplier), colour and weight from the theme, in one call. */
fun TextView.style(theme: Theme, size: Float, color: Int = theme.text, strong: Boolean = false) {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, theme.sp(size))
    setTextColor(color)
    typeface = if (strong) theme.strong else theme.regular
}

/** The label over a group of rows (search's kinds, settings' cards). */
fun TextView.styleLabel(theme: Theme) = style(theme, Globals.Type.DETAIL, theme.muted, strong = true)

/** The tiny dim uppercase label style (a group's name on home). */
fun TextView.styleCaps(theme: Theme, size: Float) {
    style(theme, size, theme.muted)
    isAllCaps = true
    letterSpacing = Globals.Type.CAPS_TRACKING
}

/** The horizontal gravity for an anchor column (0 left · 1 centre · 2 right): places on screen, not reading directions. */
@SuppressLint("RtlHardcoded")
fun columnGravity(column: Int) = when (column) {
    0 -> Gravity.LEFT
    1 -> Gravity.CENTER_HORIZONTAL
    else -> Gravity.RIGHT
}
