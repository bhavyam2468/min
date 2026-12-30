package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.MorphDrawable
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.signals.Signal
import dev.bhavyam.min.signals.Signals
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed

/**
 * One quiet icon in home's top corner that says what is going on. Something that just began takes it
 * for a moment, with its name beside it; then it rests on what matters most. The icons turn into each
 * other. A tap does what the thing offers (the flashlight goes off, a call comes back up), or says its
 * name again when it only tells; held, it lists everything going on.
 */
@SuppressLint("ViewConstructor")
class CornerView(
    context: Context,
    private val settings: SettingsStore,
    private val signals: Signals,
    private val onTap: (Signal, View) -> Unit,
    private val onHold: (View) -> Unit,
) : View(context), Themed {

    private val d = resources.displayMetrics.density
    private var theme: Theme? = null
    private val icon = MorphDrawable()
    private val box = RectF()
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var said: CharSequence = ""

    /** What it shows, and what it takes for a moment because it just began. */
    private var shown: Signal? = null
    private var fresh: String? = null
    private val settle = Runnable {
        fresh = null
        telling.animateTo(0f, spec())
        sync()
    }

    private var wanted = false
    private var fromInk = 0
    private var ink = 0

    /** Home is being edited: it keeps out of the way. */
    var away = false
        set(value) {
            field = value
            sync()
        }

    /** The corner it is in: its words are on the inner side. */
    var onRight = true

    private val presence = Spring(PRECISION) { p ->
        alpha = p.coerceIn(0f, 1f)
        if (p <= 0f && !wanted) visibility = GONE
    }
    private val morph = Spring(PRECISION) { p ->
        icon.at(p)
        invalidate()
    }
    private val telling = Spring(PRECISION) { invalidate() }
    private val sink = Spring(PRECISION) { scaleX = it; scaleY = it }

    private val listener: (Signal?) -> Unit = { began ->
        if (began != null && isUsed(began) && isAttachedToWindow) tell(began) else sync()
    }

    init {
        visibility = GONE
        sink.snapTo(1f)
        morph.snapTo(1f)
        setOnClickListener {
            val signal = shown ?: return@setOnClickListener
            if (signal.tap == null) tell(signal) else onTap(signal, this)
        }
        setOnLongClickListener {
            feel(Haptic.Lift)
            onHold(this)
            true
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        signals.addListener(listener)
        sync()
    }

    override fun onDetachedFromWindow() {
        signals.removeListener(listener)
        removeCallbacks(settle)
        super.onDetachedFromWindow()
    }

    /** Whether the user wants [signal] here. */
    fun isUsed(signal: Signal) = when (settings[SettingsRegistry.CORNER]) {
        SettingsRegistry.CORNER_OFF -> false
        SettingsRegistry.CORNER_MUSIC -> signal.rank == Signal.Rank.Music || signal.rank == Signal.Rank.MusicReady
        else -> true
    }

    private fun tell(signal: Signal) {
        fresh = signal.id
        removeCallbacks(settle)
        postDelayed(settle, MOMENT_MS)
        sync()
        telling.animateTo(1f, spec())
    }

    /** Shows what there is to show now. */
    fun sync() {
        val now = signals.now
        val next = if (away) null else now.firstOrNull { it.id == fresh && isUsed(it) } ?: now.firstOrNull(::isUsed)
        val show = next != null
        if (next != null) {
            if (shown?.glyph !== next.glyph) {
                icon.to(next.glyph)
                if (wanted) {
                    morph.snapTo(0f)
                    morph.animateTo(1f, spec())
                } else {
                    morph.snapTo(1f)
                }
            }
            shown = next
            contentDescription = next.label
            say(next.label)
            colour()
        }
        if (show == wanted) return
        wanted = show
        if (show) visibility = VISIBLE
        presence.animateTo(if (show) 1f else 0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    private fun spec() = settings.spring(SettingsRegistry.CONTROL_MOTION)

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        sink.animateTo(if (pressed) PRESSED_SCALE else 1f, spec())
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        words.typeface = theme.strong
        words.textSize = theme.atReadingSize.em(Globals.Type.DETAIL)
        words.color = theme.text
        shown?.let { say(it.label) }
        colour()
        fromInk = ink
        invalidate()
    }

    private fun say(label: String) {
        said = TextUtils.ellipsize(label, words, WORDS_MOST_DP * d, TextUtils.TruncateAt.END)
    }

    private fun colour() {
        val t = theme ?: return
        val next = if (shown?.isOn == true) t.primary.color else Theme.withAlpha(t.text, Globals.Alpha.MUSIC_TOGGLE_IDLE)
        if (next == ink) return
        fromInk = if (morph.isRunning) ink else next
        ink = next
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val half = Globals.Space.ICON * d / 2f
        box.set(width / 2f - half, height / 2f - half, width / 2f + half, height / 2f + half)
        icon.draw(canvas, box, Theme.mix(fromInk, ink, morph.value.coerceIn(0f, 1f)))
        val p = telling.value
        if (p <= 0f || said.isEmpty()) return
        // Beside the icon, past its own box: home doesn't clip what stands in it.
        val slide = (1f - p) * WORDS_SLIDE_DP * d
        val wide = words.measureText(said, 0, said.length)
        val x = if (onRight) box.left - WORDS_GAP_DP * d - wide + slide else box.right + WORDS_GAP_DP * d - slide
        words.alpha = (p.coerceIn(0f, 1f) * OPAQUE).toInt()
        canvas.drawText(said, 0, said.length, x, height / 2f - (words.ascent() + words.descent()) / 2f, words)
    }

    private companion object {
        const val PRECISION = 0.002f
        const val PRESSED_SCALE = 0.88f
        const val OPAQUE = 255

        /** How long something that just began has the corner to itself, its name beside it. */
        const val MOMENT_MS = 3500L

        /** dp: between the icon and the words, how far they slide out from behind it, and the longest they get. */
        const val WORDS_GAP_DP = 8f
        const val WORDS_SLIDE_DP = 12f
        const val WORDS_MOST_DP = 140f
    }
}
