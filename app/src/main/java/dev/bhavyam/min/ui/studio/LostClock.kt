package dev.bhavyam.min.ui.studio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.widget.FrameLayout
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.Globals
import dev.bhavyam.min.clock.ClockSpec
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Anchor
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.home.ClockView
import dev.bhavyam.min.ui.home.HomeView

/**
 * In the editor, once every piece of the clock has been taken off: the clock's faint ghost, dashed
 * round, standing where it would go. A tap brings the clock back there, as it last was.
 * It floats over home, so showing it moves nothing.
 */
@SuppressLint("ViewConstructor")
class LostClock(
    context: Context,
    private val settings: SettingsStore,
    private val home: HomeView,
    private val onBringBack: (ClockSpec, Anchor) -> Unit,
) : FrameLayout(context), Themed {

    private val d = resources.displayMetrics.density
    private val clock = ClockView(context)
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d
        pathEffect = DashPathEffect(floatArrayOf(Globals.Space.OUTLINE_DASH * d, Globals.Space.OUTLINE_DASH * d), 0f)
    }
    private val spot = RectF()
    private val edge = RectF()
    private var radius = 0f
    private var theme: Theme? = null
    private var at = Anchor.TopLeft
    private var shown = false
    private val fade = Spring(PRECISION) { p ->
        alpha = p.coerceIn(0f, 1f) * GHOST
        if (p <= 0f && !shown) visibility = GONE
    }

    init {
        visibility = GONE
        contentDescription = "Bring the clock back"
        val pad = (Globals.Space.OUTLINE_PAD * d).toInt()
        setPadding(pad, pad, pad, pad)
        setWillNotDraw(false)
        addView(clock)
        setOnClickListener {
            val spec = theme?.tokens?.clock ?: return@setOnClickListener
            feel(Haptic.Do)
            onBringBack(whole(spec), at)
        }
    }

    /** What the clock said before its pieces came off: the most it had since the editor opened, for they come off one by one. */
    private var last = ClockSpec.DEFAULT.lines

    /** The editor opened on a home with this clock. */
    fun remember(spec: ClockSpec) {
        last = spec.lines.ifEmpty { ClockSpec.DEFAULT.lines }
    }

    /** The last clock's looks with a whole clock's pieces. */
    private fun whole(spec: ClockSpec) = spec.copy(lines = last)

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        if (theme.tokens.clock.lines.isNotEmpty()) return
        dashed.color = theme.text
        radius = theme.radiusSurface
        clock.applyTheme(Theme.derive(theme.tokens.copy(clock = whole(theme.tokens.clock)), theme.fonts, resources.displayMetrics))
    }

    /** Shows it where the clock would go if [editing] and there is no clock; otherwise it fades away. */
    fun place(editing: Boolean) {
        val lost = editing && theme?.tokens?.clock?.lines?.isEmpty() == true
        if (lost) {
            clock.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
            at = home.roomForClock(clock.measuredWidth.toFloat(), clock.measuredHeight.toFloat(), spot)
            clock.column = at.column
            translationX = spot.left - paddingLeft
            translationY = spot.top - paddingTop
        }
        if (lost == shown) return
        shown = lost
        if (lost) visibility = VISIBLE
        fade.animateTo(if (lost) 1f else 0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    override fun onDraw(canvas: Canvas) {
        edge.set(d, d, width - d, height - d)
        canvas.drawRoundRect(edge, radius, radius, dashed)
    }

    private companion object {
        const val PRECISION = 0.005f

        /** How present the ghost is, next to a real clock. */
        const val GHOST = 0.5f
    }
}
