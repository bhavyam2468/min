package dev.bhavyam.min.ui.welcome

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Fonts

/**
 * "min.", as the app says its name: the letters rise one after another, growing from thin to bold, and
 * the full stop drops in and bounces. Then the whole name goes down to the foot of the screen, small ([sink]).
 */
@SuppressLint("ViewConstructor")
class NameView(context: Context, private val settings: SettingsStore, private val fonts: Fonts) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val widths = FloatArray(LETTERS.length)

    /** 0 nothing … 1 all letters up. */
    private val rise = Spring(PRECISION) { invalidate() }
    private val drop = Spring(PRECISION) { invalidate() }
    private val sink = Spring(PRECISION) { invalidate() }

    /** The room (px) kept clear at the foot of the screen. */
    var foot = 0f

    private val dropDot = Runnable { drop.animateTo(1f, settings.spring(SettingsRegistry.POPUP_MOTION)) }

    init {
        contentDescription = "min"
    }

    /** Says the name; [said] runs once it stands. */
    fun say(said: () -> Unit) {
        rise.onRest = { postDelayed(said, REST_MS) }
        rise.animateTo(1f, settings.spring(SettingsRegistry.WELCOME_MOTION))
        postDelayed(dropDot, DOT_MS)
    }

    fun sink() = sink.animateTo(1f, settings.spring(SettingsRegistry.WELCOME_MOTION))

    override fun onDraw(canvas: Canvas) {
        val down = sink.value
        val size = minOf(width, height) * (BIG + (SMALL - BIG) * down)
        paint.textSize = size
        paint.typeface = fonts.typeface(INTER, BOLD)
        var whole = 0f
        for (i in LETTERS.indices) {
            widths[i] = paint.measureText(LETTERS, i, i + 1) + TRACKING * size
            whole += widths[i]
        }
        val r = size * DOT
        whole += DOT_GAP * size + 2 * r
        val base = height * MIDDLE + (height - foot - height * MIDDLE) * down + size * X_HEIGHT / 2f
        var x = (width - whole) / 2f
        for (i in LETTERS.indices) {
            // Each letter runs its own stretch of the rise, a little after the one before.
            val p = ((rise.value - i * LAG) / (1f - (LETTERS.length - 1) * LAG)).coerceIn(0f, 1f)
            if (p > 0f) {
                paint.typeface = fonts.typeface(INTER, THIN + ((BOLD - THIN) * p / WEIGHT_STEP).toInt() * WEIGHT_STEP)
                paint.alpha = (p * OPAQUE).toInt()
                canvas.drawText(LETTERS, i, i + 1, x + (widths[i] - TRACKING * size - paint.measureText(LETTERS, i, i + 1)) / 2f, base + (1f - p) * size * RISE, paint)
            }
            x += widths[i]
        }
        val d = drop.value
        if (d > 0f) {
            paint.alpha = (d.coerceIn(0f, 1f) * OPAQUE).toInt()
            canvas.drawCircle(x + DOT_GAP * size + r, base - r - (1f - d) * size * DROP, r, paint)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(dropDot)
        rise.onRest = null
        super.onDetachedFromWindow()
    }

    private companion object {
        const val LETTERS = "min"
        val INTER = Fonts.ALL.indexOfFirst { it.name == "Inter" }
        const val PRECISION = 0.001f
        const val OPAQUE = 255

        /** The name's text size, as shares of the screen's short side: as it is said, and at the foot. */
        const val BIG = 0.3f
        const val SMALL = 0.075f
        const val MIDDLE = 0.47f

        // Shares of the text size.
        const val TRACKING = -0.035f
        const val DOT = 0.081f
        const val DOT_GAP = 0.045f
        const val X_HEIGHT = 0.55f
        const val RISE = 0.36f
        const val DROP = 1.1f

        const val THIN = 100
        const val BOLD = 600
        const val WEIGHT_STEP = 20
        const val LAG = 0.16f
        const val DOT_MS = 420L
        const val REST_MS = 450L
    }
}
