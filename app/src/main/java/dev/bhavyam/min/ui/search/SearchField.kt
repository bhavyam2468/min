package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.IconButton
import dev.bhavyam.min.ui.common.Themed

/**
 * The search field: a soft bar, shaped like every other button (the corner token), with the query
 * and — in muted ink right after what was typed — the rest of the top hit's name when it starts
 * the same way ("wha|tsApp"; tap it to take it). Its leading glyph is what Enter will do, and
 * tapping it does that. Once something is typed and there is someone to ask, a send button (›)
 * puts it to the AI outright, whatever else matched.
 *
 * While typing, the bar answers each keystroke with subtle physical weight, a soft palette-tinted
 * under-glass glow that rides behind the gliding caret and fades once hands stop, and gentle edge
 * energy that builds with fast cadence and settles at rest. When idle, nothing animates or draws.
 */
@SuppressLint("ViewConstructor")
class SearchField(
    context: Context,
    private val settings: SettingsStore,
    private val onChange: (CharSequence) -> Unit,
    private val onEnter: () -> Unit,
    onPick: (Int) -> Unit,
    onSend: () -> Unit,
) : LinearLayout(context), Themed {

    val input = GhostInput(context, settings)
    private val glyph = GlyphView(context, settings).apply {
        contentDescription = "Go"
        setOnClickListener { onEnter() }
        this.onPick = onPick
    }
    private val send = IconButton(context, Icons.chevron, settings, "Ask AI", inBar = true).apply {
        visibility = GONE
        setOnClickListener { onSend() }
    }
    private val shape = GradientDrawable()
    private val barClipPath = Path()
    private val barRect = RectF()
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var accentColor = 0
    private var edgeColor = 0
    private var strokeWidth = 0
    private var barCornerRadius = 0f
    private var sendShift = 0f
    private var sendShown = false
    private var keyDipMaxPx = 0f
    private var enterDipPx = 0f
    private var glowRadius = 0f
    private var glowPeakAlpha = 0f
    private var glowEnergyAlpha = 0f
    private var energyStrokeMax = 0f
    private var lastKeyAt = 0L

    /** Smoothly reveals/hides the send button (0 hidden … 1 shown). */
    private val sendSpring = Spring(PRECISION) { updateSendTransform() }.also {
        it.onRest = { if (!sendShown) send.visibility = GONE }
    }

    /** Tactile press scale give on the send button (0 idle … 1 pressed). */
    private val sendPress = Spring(PRECISION) { updateSendTransform() }

    /** Subtle breath of the bar's hairline & scale when the #1 top hit locks onto a new result. */
    private val hitPulse = Spring(PRECISION) {
        updateBarEdge()
        applyBarTransform()
    }

    /** Subtle downward give per keystroke (velocity-impulsed, returns smoothly to 0). */
    private val barDip = Spring(PRECISION) { applyBarTransform() }

    /** Firmer tactile weight on Enter (velocity-impulsed, returns smoothly to 0). */
    private val enterPulse = Spring(PRECISION) { applyBarTransform() }

    /** Soft under-glass caret glow (0 off … 1 lit while typing, fades after pause). */
    private val glowSpring = Spring(PRECISION) { invalidate() }

    /** Typing cadence energy (0 calm … 1 brisk typing, warms glow & whisper edge, settles on pause). */
    private val energySpring = Spring(PRECISION) {
        updateBarEdge()
        invalidate()
    }

    private val fadeGlowRunnable = Runnable {
        glowSpring.animateTo(0f, settings.spring(SettingsRegistry.THEME_MOTION))
    }
    private val calmEnergyRunnable = Runnable {
        energySpring.animateTo(0f, settings.spring(SettingsRegistry.THEME_MOTION))
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = shape
        setWillNotDraw(false)
        addView(glyph)
        addView(input, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(send)
        wireSendPress()

        input.onCaretMoved = {
            if (glowSpring.value > MIN_VISIBLE_ALPHA) invalidate()
        }
        input.onTypingEdit = { edit, completionAccepted ->
            onKeyImpact(edit, completionAccepted)
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                input.writing = Query.isWriting(s)
                onChange(s)
            }
        })
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (enter) onEnter()
            enter
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireSendPress() {
        send.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> sendPress.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> sendPress.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
            }
            false
        }
    }

    /** What Enter can do now, turned to [pick] ([Icons.search] alone for nothing yet). */
    fun showGlyphs(glyphs: List<Icons.Icon>, pick: Int, animate: Boolean) = glyph.show(glyphs, pick, animate)

    /** Subtle spring breath when the top hit changes as you type, synced with the leading glyph. */
    fun pulseTopHit() {
        hitPulse.snapTo(1f)
        hitPulse.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        glyph.pop(TOP_HIT_GLYPH_POP)
    }

    /** Physical bar weight and leading glyph pop when Enter runs. */
    fun pulseEnter() {
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        enterPulse.animateTo(0f, spec, ENTER_DIP_VELOCITY)
        glyph.pop(ENTER_GLYPH_POP)
    }

    /** Stops glow, energy, and caret blink when search closes or resets so nothing runs at rest. */
    fun calm() {
        removeCallbacks(fadeGlowRunnable)
        removeCallbacks(calmEnergyRunnable)
        glowSpring.snapTo(0f)
        energySpring.snapTo(0f)
        barDip.snapTo(0f)
        enterPulse.snapTo(0f)
        hitPulse.snapTo(0f)
        sendPress.snapTo(0f)
        input.calm()
    }

    /** Whether the send button is offered (something typed, and someone to ask). */
    fun showSend(shown: Boolean, animate: Boolean = true) {
        if (shown == sendShown && (shown == (send.visibility == VISIBLE))) return
        sendShown = shown
        if (shown) {
            if (send.visibility != VISIBLE) {
                send.visibility = VISIBLE
                if (animate) sendSpring.snapTo(0f)
            }
            if (animate) sendSpring.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION)) else sendSpring.snapTo(1f)
        } else {
            if (animate && send.visibility == VISIBLE) {
                sendSpring.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
            } else {
                sendSpring.snapTo(0f)
                send.visibility = GONE
            }
        }
    }

    private fun onKeyImpact(edit: TypingDiff.MutableEdit, completionAccepted: Boolean) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastKeyAt > 0L) now - lastKeyAt else CADENCE_SLOW_MS
        lastKeyAt = now

        val control = settings.spring(SettingsRegistry.CONTROL_MOTION)
        val impulse = when {
            completionAccepted -> COMPLETION_DIP_VELOCITY
            edit.kind == TypingDiff.Kind.INSERT_SWEEP -> SWEEP_DIP_VELOCITY
            edit.kind == TypingDiff.Kind.DELETE_CHAR || edit.kind == TypingDiff.Kind.DELETE_RANGE -> DELETE_DIP_VELOCITY
            else -> KEY_DIP_VELOCITY
        }
        val nextVelocity = (barDip.velocity + impulse).coerceAtMost(MAX_DIP_VELOCITY)
        barDip.animateTo(0f, control, nextVelocity)

        // Flare the under-glass caret glow behind the caret; fade smoothly after hands pause.
        val glowTarget = if (completionAccepted) 1f else GLOW_KEY_TARGET
        glowSpring.animateTo(glowTarget, control, GLOW_FLARE_VELOCITY)
        removeCallbacks(fadeGlowRunnable)
        postDelayed(fadeGlowRunnable, GLOW_HOLD_MS)

        // Build gentle cadence energy on fast typing; settle cleanly on pause.
        val boost = when {
            completionAccepted -> ENERGY_ACCEPT_BOOST
            dt < CADENCE_FAST_MS -> ENERGY_FAST_BOOST
            dt < CADENCE_MEDIUM_MS -> ENERGY_MEDIUM_BOOST
            else -> ENERGY_BASE_BOOST
        }
        val nextEnergy = (energySpring.target + boost).coerceIn(0f, 1f)
        energySpring.animateTo(nextEnergy, settings.spring(SettingsRegistry.THEME_MOTION))
        removeCallbacks(calmEnergyRunnable)
        postDelayed(calmEnergyRunnable, ENERGY_CALM_MS)
    }

    private fun applyBarTransform() {
        val dip = barDip.value.coerceIn(-0.4f, 1.4f)
        val enter = enterPulse.value.coerceIn(-0.4f, 1.5f)
        val hit = hitPulse.value.coerceIn(0f, 1f)
        translationY = dip * keyDipMaxPx + enter * enterDipPx
        val scale = 1f + hit * HIT_SCALE_BUMP - dip.coerceAtLeast(0f) * KEY_SCALE_GIVE - enter.coerceAtLeast(0f) * ENTER_SCALE_GIVE
        scaleX = scale
        scaleY = scale
    }

    private fun updateBarEdge() {
        if (strokeWidth <= 0) return
        val hit = hitPulse.value.coerceIn(0f, 1f)
        val energy = energySpring.value.coerceIn(0f, 1f)
        val hitAlpha = hit * HIT_STROKE_ALPHA
        val energyAlpha = energy * energyStrokeMax
        if (hitAlpha <= MIN_VISIBLE_ALPHA && energyAlpha <= MIN_VISIBLE_ALPHA) {
            shape.setStroke(strokeWidth, Color.TRANSPARENT)
            return
        }
        // Blend quietly between the top-hit breath and typing energy, capped well below a bright line.
        val alpha = maxOf(hitAlpha, energyAlpha).coerceIn(0f, HIT_STROKE_ALPHA)
        val color = if (hitAlpha >= energyAlpha) accentColor else edgeColor
        shape.setStroke(strokeWidth, Color.argb((alpha * OPAQUE).toInt(), Color.red(color), Color.green(color), Color.blue(color)))
    }

    private fun updateSendTransform() {
        val c = sendSpring.value.coerceIn(0f, 1f)
        val press = sendPress.value.coerceIn(0f, 1f)
        send.alpha = c
        val s = (SEND_SCALE_FROM + (1f - SEND_SCALE_FROM) * c) * (1f - press * SEND_PRESS_DIP)
        send.scaleX = s
        send.scaleY = s
        send.translationX = (1f - c) * sendShift
    }

    private fun updateClipPath() {
        barClipPath.reset()
        if (width <= 0 || height <= 0) return
        barRect.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = minOf(barCornerRadius, height * 0.5f)
        barClipPath.addRoundRect(barRect, r, r, Path.Direction.CW)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateClipPath()
    }

    override fun onDraw(canvas: Canvas) {
        val g = glowSpring.value.coerceIn(0f, 1f)
        val e = energySpring.value.coerceIn(0f, 1f)
        val alpha = g * (glowPeakAlpha + e * glowEnergyAlpha)
        if (alpha <= MIN_VISIBLE_ALPHA || glowRadius <= 0f || width <= 0 || height <= 0) return
        val cx = (input.left + input.caretCanvasX - input.scrollX).coerceIn(0f, width.toFloat())
        val cy = (input.top + input.caretCanvasCenterY - input.scrollY).coerceIn(0f, height.toFloat())
        val sx = GLOW_STRETCH_X + e * GLOW_ENERGY_STRETCH_X
        val sy = GLOW_STRETCH_Y + e * GLOW_ENERGY_STRETCH_Y
        val save = canvas.save()
        canvas.clipPath(barClipPath)
        canvas.translate(cx, cy)
        canvas.scale(sx, sy)
        glowPaint.alpha = (alpha * OPAQUE).toInt()
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint)
        canvas.restoreToCount(save)
    }

    override fun onDetachedFromWindow() {
        calm()
        super.onDetachedFromWindow()
    }

    override fun applyTheme(theme: Theme) {
        glyph.applyTheme(theme, theme.muted)
        send.applyTheme(theme)
        input.applyTheme(theme)
        val tinted = theme.tokens.chroma > CHROMA_THRESHOLD
        accentColor = theme.primary.ink
        edgeColor = if (tinted) theme.primary.ink else theme.text
        strokeWidth = theme.dp(HIT_STROKE_DP).toInt().coerceAtLeast(1)
        sendShift = theme.dp(SEND_SHIFT_DP)
        keyDipMaxPx = theme.dp(KEY_DIP_DP)
        enterDipPx = theme.dp(ENTER_DIP_DP)
        barCornerRadius = theme.radiusSurface
        shape.setColor(theme.glassBar)
        shape.cornerRadius = barCornerRadius
        shape.setStroke(strokeWidth, Color.TRANSPARENT)

        // Prebuild the radial shader once per theme change; onDraw only translates and scales it.
        val glowColor = if (tinted) theme.primary.ink else theme.text
        glowRadius = theme.dp(GLOW_RADIUS_DP).coerceAtLeast(1f)
        glowPeakAlpha = if (theme.dark) GLOW_ALPHA_DARK else GLOW_ALPHA_LIGHT
        glowEnergyAlpha = if (theme.dark) GLOW_ENERGY_DARK else GLOW_ENERGY_LIGHT
        energyStrokeMax = if (tinted) ENERGY_STROKE_TINTED else ENERGY_STROKE_MONO
        glowPaint.shader = RadialGradient(
            0f,
            0f,
            glowRadius,
            intArrayOf(
                Theme.withAlpha(glowColor, 1f),
                Theme.withAlpha(glowColor, GLOW_MID_STOP_ALPHA),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, GLOW_MID_STOP, 1f),
            Shader.TileMode.CLAMP,
        )

        minimumHeight = theme.dp(Globals.Space.FIELD_HEIGHT).toInt()
        val pad = theme.dp(FIELD_INSET).toInt()
        setPadding(pad, 0, pad, 0)
        updateClipPath()
        updateBarEdge()
        invalidate()
    }

    companion object {
        /** What the empty field says. */
        const val HINT = "Search"

        private const val PRECISION = 0.002f
        private const val OPAQUE = 255
        private const val MIN_VISIBLE_ALPHA = 0.004f
        private const val CHROMA_THRESHOLD = 0.01f

        /** dp between the bar's rounded ends and its icons. */
        private const val FIELD_INSET = 4f
        private const val SEND_SCALE_FROM = 0.65f
        private const val SEND_SHIFT_DP = 8f
        private const val SEND_PRESS_DIP = 0.10f

        /** Bar edge hairline and top-hit pulse. */
        private const val HIT_STROKE_DP = 1f
        private const val HIT_STROKE_ALPHA = 0.24f
        private const val HIT_SCALE_BUMP = 0.006f
        private const val ENERGY_STROKE_MONO = 0.09f
        private const val ENERGY_STROKE_TINTED = 0.14f

        /** Per-key bar weight give and Enter impact (dp & spring initial velocities). */
        private const val KEY_DIP_DP = 1.6f
        private const val ENTER_DIP_DP = 3.0f
        private const val KEY_SCALE_GIVE = 0.004f
        private const val ENTER_SCALE_GIVE = 0.010f
        private const val KEY_DIP_VELOCITY = 11f
        private const val DELETE_DIP_VELOCITY = 8.5f
        private const val SWEEP_DIP_VELOCITY = 14f
        private const val COMPLETION_DIP_VELOCITY = 15f
        private const val MAX_DIP_VELOCITY = 22f
        private const val ENTER_DIP_VELOCITY = 19f
        private const val TOP_HIT_GLYPH_POP = 0.6f
        private const val ENTER_GLYPH_POP = 1.15f

        /** Soft under-glass caret glow geometry, opacity, and settle timings. */
        private const val GLOW_RADIUS_DP = 44f
        private const val GLOW_STRETCH_X = 1.35f
        private const val GLOW_STRETCH_Y = 0.85f
        private const val GLOW_ENERGY_STRETCH_X = 0.35f
        private const val GLOW_ENERGY_STRETCH_Y = 0.12f
        private const val GLOW_MID_STOP = 0.48f
        private const val GLOW_MID_STOP_ALPHA = 0.34f
        private const val GLOW_ALPHA_DARK = 0.095f
        private const val GLOW_ENERGY_DARK = 0.055f
        private const val GLOW_ALPHA_LIGHT = 0.075f
        private const val GLOW_ENERGY_LIGHT = 0.045f
        private const val GLOW_KEY_TARGET = 0.86f
        private const val GLOW_FLARE_VELOCITY = 3.2f
        private const val GLOW_HOLD_MS = 380L

        /** Cadence windows (ms) that build and calm typing energy. */
        private const val CADENCE_FAST_MS = 140L
        private const val CADENCE_MEDIUM_MS = 260L
        private const val CADENCE_SLOW_MS = 500L
        private const val ENERGY_FAST_BOOST = 0.24f
        private const val ENERGY_MEDIUM_BOOST = 0.13f
        private const val ENERGY_BASE_BOOST = 0.05f
        private const val ENERGY_ACCEPT_BOOST = 0.32f
        private const val ENERGY_CALM_MS = 460L
    }
}
