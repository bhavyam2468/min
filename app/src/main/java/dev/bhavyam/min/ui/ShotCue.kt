package dev.bhavyam.min.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.Theme

/**
 * What stands on the emptied screen until the wallpaper is alone on it: what to do, then 3, 2, 1, then
 * nothing, so nothing of it is in the screenshot. If none is taken it comes back and says how.
 */
@SuppressLint("ViewConstructor")
class ShotCue(context: Context, private val settings: SettingsStore, private val fonts: Fonts) : View(context) {

    /** One thing said: its lines, how long it stands, and whether it is a number, said big. */
    private class Say(val lines: List<String>, val millis: Long, val isNumber: Boolean = false)

    /** Nothing of this is on the screen now. */
    val isClear get() = queue.isEmpty() && !presence.isRunning && presence.value <= 0f

    private val queue = ArrayDeque<Say>()
    private var shown: Say? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = fonts.typeface(Fonts.ALL.indexOfFirst { it.name == "Inter" }, WEIGHT)
    }

    /** 0 gone … 1 said. */
    private val presence = Spring(PRECISION) { invalidate() }
    private val next: Runnable = Runnable { advance() }
    private val again: Runnable = Runnable { begin(again = true) }

    /** Says it from the start; [again] when nothing came of it the first time. */
    fun begin(again: Boolean) {
        removeCallbacks(next)
        removeCallbacks(this.again)
        queue.clear()
        queue += Say(if (again) HOW else WHAT, WORDS_MS)
        for (n in COUNT_FROM downTo 1) queue += Say(listOf(n.toString()), COUNT_MS, isNumber = true)
        advance()
    }

    private fun advance() {
        val say = queue.removeFirstOrNull()
        if (say == null) {
            presence.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
            postDelayed(again, PATIENCE_MS)
            return
        }
        shown = say
        presence.snapTo(0f)
        presence.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        postDelayed(next, say.millis)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(next)
        removeCallbacks(again)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val say = shown ?: return
        val p = presence.value
        if (p <= 0f) return
        val side = minOf(width, height)
        paint.textSize = side * if (say.isNumber) NUMBER else WORDS
        val alpha = p.coerceIn(0f, 1f)
        paint.alpha = (alpha * OPAQUE).toInt()
        // Whatever the wallpaper, the words stand out from it.
        paint.setShadowLayer(side * SHADOW, 0f, 0f, Theme.withAlpha(Color.BLACK, alpha * SHADOW_ALPHA))
        val s = SCALE_FROM + (1f - SCALE_FROM) * p
        canvas.scale(s, s, width / 2f, height / 2f)
        val pitch = paint.fontSpacing
        var y = (height - pitch * say.lines.size) / 2f - paint.ascent()
        for (line in say.lines) {
            canvas.drawText(line, width / 2f, y, paint)
            y += pitch
        }
    }

    private companion object {
        val WHAT = listOf("Take a screenshot", "when this is gone")
        val HOW = listOf("Power and volume down,", "both at once,", "when this is gone")
        const val COUNT_FROM = 3
        const val WORDS_MS = 2200L
        const val COUNT_MS = 850L

        /** How long the empty screen waits for a screenshot before saying it again. */
        const val PATIENCE_MS = 7000L

        const val PRECISION = 0.004f
        const val OPAQUE = 255
        const val WEIGHT = 600

        /** Shares of the screen's short side. */
        const val WORDS = 0.075f
        const val NUMBER = 0.5f
        const val SHADOW = 0.06f
        const val SHADOW_ALPHA = 0.55f
        const val SCALE_FROM = 0.86f
    }
}
