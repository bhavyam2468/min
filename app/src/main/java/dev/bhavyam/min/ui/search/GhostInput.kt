package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.TextPaint
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.style
import kotlin.math.abs

/**
 * The query input inside [SearchField]: glides its caret on springs (stretching subtly in the
 * direction of travel during fast typing, with a soft idle blink that stops redrawing between
 * beats), animates arriving and leaving characters without touching `Editable` spans (preserving
 * Gboard composing, swipe, autocorrect, RTL, emoji, selection, and multiline scroll), sweeps
 * pasted or accepted completions left-to-right, and draws the muted inline completion right after
 * the caret.
 */
@SuppressLint("ViewConstructor")
class GhostInput(context: Context, private val settings: SettingsStore) : EditText(context) {

    /** Notified on user-driven text changes (never on silent programmatic fills). */
    var onTypingEdit: ((TypingDiff.MutableEdit, completionAccepted: Boolean) -> Unit)? = null

    /** Notified when the gliding caret moves so the enclosing bar can track its under-glass glow. */
    var onCaretMoved: (() -> Unit)? = null

    /** Current caret X in this view's content coordinates (before scroll). */
    val caretCanvasX: Float get() = caretX.value

    /** Current caret vertical center in this view's content coordinates (before scroll). */
    val caretCanvasCenterY: Float get() = caretY.value + caretHeight * 0.5f

    /** Whether Enter starts a new line (writing) rather than searching; the keyboard is told when it changes. */
    var writing = false
        set(value) {
            if (field == value) return
            field = value
            context.getSystemService(InputMethodManager::class.java)?.restartInput(this)
        }

    // ---------------------------------------------------------------- paints & geometry

    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val charPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val caretRect = RectF()
    private val transparentCursor = ColorDrawable(Color.TRANSPARENT)

    private var textColor = Color.WHITE
    private var textBaseAlpha = OPAQUE
    private var ghostBaseColor = Color.GRAY
    private var ghostBaseAlpha = OPAQUE
    private var caretBaseAlpha = OPAQUE

    private var caretWidthPx = 0f
    private var maxCaretStretchPx = 0f
    private var maxCaretStretchYPx = 0f
    private var charRisePx = 0f
    private var charFallPx = 0f
    private var ghostSlidePx = 0f
    private var caretHeight = 0f

    // ---------------------------------------------------------------- inline completion

    private var ghost = ""

    /** What Enter will do, said after the name ("— Open"). */
    private var verb = ""
    private val ghostFade = Spring(PRECISION) { invalidate() }
    private var nextInsertIsCompletionAccept = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchOnGhost = false

    // ---------------------------------------------------------------- gliding caret & idle blink

    private var caretInitialized = false
    private var caretTargetX = 0f
    private var caretTargetY = 0f
    private var caretDimmed = false

    private val caretX = Spring(CARET_PRECISION) {
        onCaretMoved?.invoke()
        invalidate()
    }
    private val caretY = Spring(CARET_PRECISION) {
        onCaretMoved?.invoke()
        invalidate()
    }
    private val caretBlink = Spring(PRECISION) { invalidate() }.also {
        it.snapTo(1f)
        it.onRest = { scheduleNextBlink() }
    }
    private val blinkRunnable = Runnable { toggleBlink() }

    // ---------------------------------------------------------------- pooled character slots

    private inner class ArrivingSlot {
        var active = false
        var start = 0
        var end = 0
        val spring = Spring(PRECISION) { invalidate() }.also {
            it.onRest = {
                active = false
                invalidate()
            }
        }
    }

    private inner class LeavingSlot {
        var active = false
        val chars = CharArray(MAX_CLUSTER_CHARS)
        var len = 0
        var x = 0f
        var baselineY = 0f
        var centerY = 0f
        var width = 0f
        var isRtl = false
        val spring = Spring(PRECISION) { invalidate() }.also {
            it.onRest = {
                active = false
                invalidate()
            }
        }
    }

    private val arriving = Array(POOL_SIZE) { ArrivingSlot() }
    private var nextArrivingSlot = 0
    private val leaving = Array(POOL_SIZE) { LeavingSlot() }
    private var nextLeavingSlot = 0

    // Left-to-right sweep for paste, swipe words, autocorrect, and accepted completions.
    private var sweepActive = false
    private var sweepFromMuted = false
    private var sweepStart = 0
    private var sweepEnd = 0
    private var sweepClusters = 0
    private val sweepSpring = Spring(PRECISION) { invalidate() }.also {
        it.onRest = {
            sweepActive = false
            invalidate()
        }
    }

    // Reusable diff state (zero allocations per keystroke).
    private val lastText = StringBuilder(INITIAL_TEXT_CAP)
    private val edit = TypingDiff.MutableEdit()
    private var silentChange = false

    // Pre-edit caret & deletion snapshot captured in beforeTextChanged while old Layout is live.
    private var preCaretOffset = -1
    private var preCaretX = 0f
    private var preCaretBaseline = 0f
    private var preCaretIsRtl = false
    private var preDelValid = false
    private var preDelStart = 0
    private var preDelEnd = 0
    private var preDelX = 0f
    private var preDelBaseline = 0f
    private var preDelIsRtl = false

    init {
        hint = SearchField.HINT
        background = null
        gravity = Gravity.TOP or Gravity.START
        // Multi-line first: a single-line input type would undo the wrapping set after it.
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_FILTER
        isSingleLine = false
        maxLines = MAX_LINES
        setHorizontallyScrolling(false)
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        textCursorDrawable = transparentCursor
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                capturePreEdit(s, start, count)
            }

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable) {
                handleAfterTextChanged(s)
            }
        })
    }

    /** A multi-line field's Enter makes new lines; until it is [writing], Enter is the search key. */
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs)
        if (!writing) outAttrs.imeOptions = outAttrs.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION.inv()
        return connection
    }

    /** Sets [value] without triggering arriving/leaving character animations (used on open/reset). */
    fun setTextSilently(value: CharSequence) {
        clearTypingAnimations()
        ghost = ""
        ghostFade.snapTo(0f)
        silentChange = true
        try {
            setText(value)
        } finally {
            silentChange = false
        }
        lastText.setLength(0)
        lastText.append(text)
        caretInitialized = false
        layout?.let { syncCaretTarget(it, animate = false) }
    }

    /** The rest of the top hit's name, drawn after the typed text ("" for none). */
    fun setVerb(label: String) {
        val said = if (label.isEmpty()) "" else "  —  $label"
        if (said == verb) return
        verb = said
        invalidate()
    }

    fun setCompletion(completion: String, animate: Boolean = true) {
        if (completion == ghost) return
        val wasEmpty = ghost.isEmpty()
        ghost = completion
        if (completion.isEmpty() || !animate) {
            ghostFade.snapTo(if (completion.isEmpty()) 0f else 1f)
        } else if (wasEmpty || ghostFade.value < 0.5f) {
            ghostFade.snapTo(0f)
            ghostFade.animateTo(1f, settings.spring(SettingsRegistry.RESULTS_MOTION))
        } else {
            // Switching between completions: crisp soft fade from partial alpha so it feels fluid.
            ghostFade.snapTo(COMPLETION_SWAP_FLOOR)
            ghostFade.animateTo(1f, settings.spring(SettingsRegistry.RESULTS_MOTION))
        }
        invalidate()
    }

    /** Stops idle caret blink and clears transient typing slots (called when search closes/resets). */
    fun calm() {
        removeCallbacks(blinkRunnable)
        caretBlink.snapTo(1f)
        caretDimmed = false
        clearTypingAnimations()
    }

    fun applyTheme(theme: Theme) {
        style(theme, Globals.Type.INPUT)
        setHintTextColor(theme.muted)
        highlightColor = Theme.withAlpha(theme.text, Globals.Alpha.SCRIM)
        textCursorDrawable = transparentCursor
        textColor = theme.text
        textBaseAlpha = Color.alpha(theme.text)
        ghostBaseColor = theme.muted
        ghostBaseAlpha = Color.alpha(theme.muted)
        caretBaseAlpha = Color.alpha(theme.text)
        caretPaint.color = theme.text
        ghostPaint.color = theme.muted
        ghostPaint.typeface = theme.regular
        ghostPaint.textSize = textSize
        caretWidthPx = theme.dp(CURSOR_WIDTH_DP).coerceAtLeast(1.5f)
        maxCaretStretchPx = theme.dp(CARET_MAX_STRETCH_X_DP)
        maxCaretStretchYPx = theme.dp(CARET_MAX_STRETCH_Y_DP)
        charRisePx = theme.dp(CHAR_RISE_DP)
        charFallPx = theme.dp(CHAR_FALL_DP)
        ghostSlidePx = theme.dp(GHOST_SLIDE_DP)
        val padY = theme.dp(LINE_PAD_DP).toInt()
        setPadding(0, padY, 0, padY)
        invalidate()
    }

    // ---------------------------------------------------------------- text & selection lifecycle

    private fun capturePreEdit(s: CharSequence, start: Int, count: Int) {
        preDelValid = false
        val l = layout ?: return
        val sel = selectionStart
        if (sel == selectionEnd && sel in 0..s.length) {
            preCaretOffset = sel
            val line = l.getLineForOffset(sel)
            preCaretX = compoundPaddingLeft + l.getPrimaryHorizontal(sel)
            preCaretBaseline = extendedPaddingTop + l.getLineBaseline(line).toFloat()
            preCaretIsRtl = sel > 0 && l.isRtlCharAt(sel - 1)
        } else {
            preCaretOffset = -1
        }
        if (count in 1..MAX_CLUSTER_CHARS && start >= 0 && start + count <= s.length) {
            val line = l.getLineForOffset(start)
            val end = start + count
            if (end <= l.getLineEnd(line)) {
                val x0 = compoundPaddingLeft + l.getPrimaryHorizontal(start)
                val x1 = compoundPaddingLeft + clusterEndX(l, line, end, s.length)
                preDelX = minOf(x0, x1)
                preDelBaseline = extendedPaddingTop + l.getLineBaseline(line).toFloat()
                preDelIsRtl = l.isRtlCharAt(start)
                preDelStart = start
                preDelEnd = end
                preDelValid = true
            }
        }
    }

    private fun handleAfterTextChanged(s: Editable) {
        val accepted = nextInsertIsCompletionAccept
        nextInsertIsCompletionAccept = false
        if (silentChange) {
            lastText.setLength(0)
            lastText.append(s)
            return
        }

        // Advance inline completion cleanly if the typed character matches its next letter.
        if (ghost.isNotEmpty() && !accepted) {
            val next = TypingDiff.advanceCompletion(ghost, lastText, s)
            if (next != ghost) {
                ghost = next
                if (next.isEmpty()) ghostFade.snapTo(0f)
            }
        } else if (accepted) {
            ghost = ""
            ghostFade.snapTo(0f)
        }

        val cursorHint = if (selectionStart == selectionEnd) selectionStart else -1
        TypingDiff.diffInto(lastText, s, edit, cursorHint)

        if (edit.kind != TypingDiff.Kind.NONE) {
            shiftActiveArriving(edit.start, edit.removedEnd, edit.insertedCount - edit.removedCount)
            when (edit.kind) {
                TypingDiff.Kind.INSERT_CHAR -> {
                    if (accepted) {
                        startSweep(edit.start, edit.insertedEnd, edit.insertedClusters, fromMuted = true)
                    } else {
                        startArriving(edit.start, edit.insertedEnd)
                    }
                }
                TypingDiff.Kind.INSERT_SWEEP -> {
                    startSweep(edit.start, edit.insertedEnd, edit.insertedClusters, fromMuted = accepted)
                }
                TypingDiff.Kind.DELETE_CHAR -> {
                    startLeaving(lastText, edit.start, edit.removedEnd)
                }
                TypingDiff.Kind.DELETE_RANGE -> {
                    if (edit.removedClusters in 1..MAX_RANGE_FALL_CLUSTERS) {
                        spawnRangeLeaving(lastText, edit.start, edit.removedEnd)
                    }
                }
                TypingDiff.Kind.REPLACE -> {
                    startSweep(edit.start, edit.insertedEnd, edit.insertedClusters, fromMuted = accepted)
                }
                TypingDiff.Kind.NONE -> Unit
            }
            wakeBlink()
            onTypingEdit?.invoke(edit, accepted)
        }

        lastText.setLength(0)
        lastText.append(s)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (selStart != selEnd) {
            clearTypingAnimations()
            removeCallbacks(blinkRunnable)
            caretBlink.snapTo(1f)
            invalidate()
            return
        }
        val l = layout
        if (l != null) syncCaretTarget(l, animate = caretInitialized)
        if (isFocused) wakeBlink()
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        if (focused) {
            layout?.let { syncCaretTarget(it, animate = false) }
            wakeBlink()
        } else {
            removeCallbacks(blinkRunnable)
            caretBlink.snapTo(1f)
            caretDimmed = false
        }
        invalidate()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val l = layout ?: return
        if (selectionStart == selectionEnd) syncCaretTarget(l, animate = caretInitialized)
    }

    override fun onScrollChanged(horiz: Int, vert: Int, oldHoriz: Int, oldVert: Int) {
        super.onScrollChanged(horiz, vert, oldHoriz, oldVert)
        if (horiz != oldHoriz || vert != oldVert) onCaretMoved?.invoke()
    }

    override fun onDetachedFromWindow() {
        calm()
        super.onDetachedFromWindow()
    }

    // ---------------------------------------------------------------- typing animation slots

    private fun shiftActiveArriving(editStart: Int, editRemovedEnd: Int, delta: Int) {
        for (slot in arriving) {
            if (!slot.active) continue
            when {
                slot.end <= editStart -> Unit
                slot.start >= editRemovedEnd -> {
                    slot.start += delta
                    slot.end += delta
                }
                else -> {
                    slot.active = false
                    slot.spring.stop()
                }
            }
        }
        if (sweepActive) {
            when {
                sweepEnd <= editStart -> Unit
                sweepStart >= editRemovedEnd -> {
                    sweepStart += delta
                    sweepEnd += delta
                }
                else -> {
                    sweepActive = false
                    sweepSpring.stop()
                }
            }
        }
    }

    private fun startArriving(start: Int, end: Int) {
        val slot = arriving[nextArrivingSlot]
        nextArrivingSlot = (nextArrivingSlot + 1) % POOL_SIZE
        slot.start = start
        slot.end = end
        slot.active = true
        slot.spring.snapTo(0f)
        slot.spring.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private fun startSweep(start: Int, end: Int, clusters: Int, fromMuted: Boolean) {
        val clampedClusters = clusters.coerceAtMost(MAX_SWEEP_CLUSTERS)
        if (clampedClusters <= 0) return
        val text = text ?: return
        var pos = start
        var count = 0
        while (pos < end && pos < text.length && count < clampedClusters) {
            pos = TypingDiff.nextClusterEnd(text, pos, end)
            count++
        }
        sweepStart = start
        sweepEnd = pos
        sweepClusters = count
        sweepFromMuted = fromMuted
        sweepActive = true
        sweepSpring.snapTo(0f)
        val motion = if (fromMuted) SettingsRegistry.CONTROL_MOTION else SettingsRegistry.RESULTS_MOTION
        sweepSpring.animateTo(1f, settings.spring(motion))
    }

    private fun startLeaving(source: CharSequence, start: Int, end: Int) {
        val len = (end - start).coerceAtMost(MAX_CLUSTER_CHARS)
        if (len <= 0) return
        // Skip pure whitespace or newlines so deleting a space never drops an invisible box.
        if (len == 1 && source[start].isWhitespace()) return
        val slot = leaving[nextLeavingSlot]
        nextLeavingSlot = (nextLeavingSlot + 1) % POOL_SIZE
        for (i in 0 until len) slot.chars[i] = source[start + i]
        slot.len = len
        val w = paint.measureText(slot.chars, 0, len)
        slot.width = w
        when {
            preDelValid && preDelStart == start && preDelEnd == end -> {
                slot.x = preDelX
                slot.baselineY = preDelBaseline
                slot.isRtl = preDelIsRtl
            }
            preCaretOffset == end -> {
                slot.x = if (preCaretIsRtl) preCaretX else preCaretX - w
                slot.baselineY = preCaretBaseline
                slot.isRtl = preCaretIsRtl
            }
            preCaretOffset == start -> {
                slot.x = if (preCaretIsRtl) preCaretX - w else preCaretX
                slot.baselineY = preCaretBaseline
                slot.isRtl = preCaretIsRtl
            }
            else -> {
                slot.x = caretX.value
                slot.baselineY = caretY.value - paint.fontMetrics.ascent * CARET_ASCENT_FACTOR
                slot.isRtl = false
            }
        }
        slot.centerY = slot.baselineY + paint.fontMetrics.ascent * 0.4f
        slot.active = true
        slot.spring.snapTo(0f)
        slot.spring.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private fun spawnRangeLeaving(source: CharSequence, start: Int, end: Int) {
        if (!preDelValid) return
        var cursorX = preDelX
        var pos = start
        var spawned = 0
        while (pos < end && spawned < POOL_SIZE) {
            val next = TypingDiff.nextClusterEnd(source, pos, end)
            val len = (next - pos).coerceAtMost(MAX_CLUSTER_CHARS)
            if (len > 0 && !(len == 1 && source[pos].isWhitespace())) {
                val slot = leaving[nextLeavingSlot]
                nextLeavingSlot = (nextLeavingSlot + 1) % POOL_SIZE
                for (i in 0 until len) slot.chars[i] = source[pos + i]
                slot.len = len
                val w = paint.measureText(slot.chars, 0, len)
                slot.width = w
                slot.x = cursorX
                slot.baselineY = preDelBaseline
                slot.centerY = preDelBaseline + paint.fontMetrics.ascent * 0.4f
                slot.isRtl = preDelIsRtl
                slot.active = true
                slot.spring.snapTo(0f)
                slot.spring.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                cursorX += w
                spawned++
            } else if (len > 0) {
                cursorX += paint.measureText(source, pos, next)
            }
            pos = next
        }
    }

    private fun clearTypingAnimations() {
        for (slot in arriving) {
            if (slot.active) {
                slot.active = false
                slot.spring.stop()
            }
        }
        for (slot in leaving) {
            if (slot.active) {
                slot.active = false
                slot.spring.stop()
            }
        }
        if (sweepActive) {
            sweepActive = false
            sweepSpring.stop()
        }
    }

    private fun hasActiveArriving(): Boolean {
        for (slot in arriving) if (slot.active) return true
        return false
    }

    // ---------------------------------------------------------------- caret & blink

    private fun syncCaretTarget(layout: Layout, animate: Boolean) {
        val sel = selectionStart.coerceIn(0, length())
        val line = layout.getLineForOffset(sel)
        val x = compoundPaddingLeft + layout.getPrimaryHorizontal(sel)
        val baseline = extendedPaddingTop + layout.getLineBaseline(line).toFloat()
        val fm = paint.fontMetrics
        val lineTop = extendedPaddingTop + layout.getLineTop(line).toFloat()
        val lineBottom = extendedPaddingTop + layout.getLineBottom(line).toFloat()
        val top = (baseline + fm.ascent * CARET_ASCENT_FACTOR).coerceAtLeast(lineTop)
        val bottom = (baseline + fm.descent * CARET_DESCENT_FACTOR).coerceAtMost(lineBottom)
        caretHeight = (bottom - top).coerceAtLeast(caretWidthPx * 2f)

        val changed = !caretInitialized || abs(x - caretTargetX) > 0.25f || abs(top - caretTargetY) > 0.25f
        caretTargetX = x
        caretTargetY = top
        if (!caretInitialized || !animate) {
            caretInitialized = true
            caretX.snapTo(x)
            caretY.snapTo(top)
        } else if (changed) {
            val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
            caretX.animateTo(x, spec)
            caretY.animateTo(top, spec)
        }
    }

    private fun wakeBlink() {
        removeCallbacks(blinkRunnable)
        caretDimmed = false
        if (caretBlink.value < 1f || caretBlink.isRunning) {
            caretBlink.snapTo(1f)
        }
        if (isFocused && isAttachedToWindow && selectionStart == selectionEnd) {
            postDelayed(blinkRunnable, BLINK_PAUSE_MS)
        }
    }

    private fun toggleBlink() {
        if (!isFocused || !isAttachedToWindow || !isShown || selectionStart != selectionEnd) return
        caretDimmed = !caretDimmed
        val target = if (caretDimmed) BLINK_DIM_ALPHA else 1f
        caretBlink.animateTo(target, settings.spring(SettingsRegistry.THEME_MOTION))
    }

    private fun scheduleNextBlink() {
        if (!isFocused || !isAttachedToWindow || !isShown || selectionStart != selectionEnd) return
        removeCallbacks(blinkRunnable)
        postDelayed(blinkRunnable, if (caretDimmed) BLINK_DIM_HOLD_MS else BLINK_LIT_HOLD_MS)
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        val l = layout
        val editable = text
        val hasSelection = selectionStart != selectionEnd
        if (hasSelection) clearTypingAnimations()
        if (l != null && !hasSelection) syncCaretTarget(l, animate = caretInitialized)

        val animated = l != null && editable != null && !hasSelection && (hasActiveArriving() || sweepActive)
        if (animated && l != null && editable != null) {
            val save = canvas.save()
            clipOutAnimatedChars(canvas, l, editable)
            super.onDraw(canvas)
            canvas.restoreToCount(save)
            drawAnimatedChars(canvas, l, editable)
        } else {
            super.onDraw(canvas)
        }

        if (l != null) {
            drawLeavingChars(canvas)
            drawGhost(canvas, l)
            if (isFocused && !hasSelection) drawCaret(canvas)
        }
    }

    private fun clipOutAnimatedChars(canvas: Canvas, layout: Layout, editable: Editable) {
        val textLen = editable.length
        for (slot in arriving) {
            if (!slot.active) continue
            if (slot.start < 0 || slot.end <= slot.start || slot.end > textLen) {
                slot.active = false
                continue
            }
            clipOutRange(canvas, layout, editable, slot.start, slot.end)
        }
        if (sweepActive) {
            if (sweepStart < 0 || sweepEnd <= sweepStart || sweepEnd > textLen) {
                sweepActive = false
            } else {
                var pos = sweepStart
                while (pos < sweepEnd) {
                    val next = TypingDiff.nextClusterEnd(editable, pos, sweepEnd)
                    clipOutRange(canvas, layout, editable, pos, next)
                    pos = next
                }
            }
        }
    }

    private fun clipOutRange(canvas: Canvas, layout: Layout, text: CharSequence, start: Int, end: Int) {
        if (start >= end || text[start] == '\n') return
        val line = layout.getLineForOffset(start)
        if (end > layout.getLineEnd(line)) return
        val x0 = compoundPaddingLeft + layout.getPrimaryHorizontal(start)
        val x1 = compoundPaddingLeft + clusterEndX(layout, line, end, text.length)
        val minX = minOf(x0, x1)
        val maxX = maxOf(x0, x1)
        if (maxX <= minX) return
        val topY = extendedPaddingTop + layout.getLineTop(line).toFloat()
        val bottomY = extendedPaddingTop + layout.getLineBottom(line).toFloat()
        canvas.clipOutRect(minX, topY, maxX, bottomY)
    }

    private fun drawAnimatedChars(canvas: Canvas, layout: Layout, editable: Editable) {
        charPaint.set(paint)
        val textLen = editable.length
        val fm = charPaint.fontMetrics
        val centerOffset = fm.ascent * 0.4f

        for (slot in arriving) {
            if (!slot.active) continue
            if (slot.start < 0 || slot.end <= slot.start || slot.end > textLen) {
                slot.active = false
                continue
            }
            val p = slot.spring.value
            drawCluster(canvas, layout, editable, slot.start, slot.end, p, fromMuted = false, centerOffset)
        }

        if (sweepActive && sweepClusters > 0) {
            if (sweepStart < 0 || sweepEnd <= sweepStart || sweepEnd > textLen) {
                sweepActive = false
            } else {
                val globalP = sweepSpring.value
                var pos = sweepStart
                var index = 0
                while (pos < sweepEnd && index < sweepClusters) {
                    val next = TypingDiff.nextClusterEnd(editable, pos, sweepEnd)
                    val localP = TypingDiff.sweepProgress(globalP, index, sweepClusters)
                    drawCluster(canvas, layout, editable, pos, next, localP, sweepFromMuted, centerOffset)
                    pos = next
                    index++
                }
            }
        }
    }

    private fun drawCluster(
        canvas: Canvas,
        layout: Layout,
        text: CharSequence,
        start: Int,
        end: Int,
        progress: Float,
        fromMuted: Boolean,
        centerOffset: Float,
    ) {
        if (start >= end || text[start] == '\n') return
        val line = layout.getLineForOffset(start)
        if (end > layout.getLineEnd(line)) return
        val x0 = compoundPaddingLeft + layout.getPrimaryHorizontal(start)
        val x1 = compoundPaddingLeft + clusterEndX(layout, line, end, text.length)
        val minX = minOf(x0, x1)
        val maxX = maxOf(x0, x1)
        if (maxX <= minX) return
        val baselineY = extendedPaddingTop + layout.getLineBaseline(line).toFloat()
        val lineStart = layout.getLineStart(line)
        val lineEnd = layout.getLineEnd(line)
        val isRtl = layout.isRtlCharAt(start)
        val clamped = progress.coerceIn(0f, 1f)

        if (fromMuted) {
            // Accepted completion stays anchored in place and turns solid from caret onward.
            charPaint.color = Theme.mix(ghostBaseColor, textColor, clamped)
            canvas.drawTextRun(text, start, end, lineStart, lineEnd, minX, baselineY, isRtl, charPaint)
        } else {
            val alpha = (clamped * ALPHA_RAMP).coerceIn(0f, 1f)
            val dy = (1f - progress) * charRisePx
            val scale = CHAR_SCALE_FROM + (1f - CHAR_SCALE_FROM) * clamped
            val cx = (minX + maxX) * 0.5f
            val cy = baselineY + centerOffset
            charPaint.color = textColor
            charPaint.alpha = (textBaseAlpha * alpha).toInt()
            val save = canvas.save()
            canvas.translate(cx, cy + dy)
            canvas.scale(scale, scale)
            canvas.translate(-cx, -cy)
            canvas.drawTextRun(text, start, end, lineStart, lineEnd, minX, baselineY, isRtl, charPaint)
            canvas.restoreToCount(save)
        }
    }

    private fun drawLeavingChars(canvas: Canvas) {
        var any = false
        for (slot in leaving) if (slot.active) { any = true; break }
        if (!any) return
        charPaint.set(paint)
        charPaint.color = textColor
        for (slot in leaving) {
            if (!slot.active) continue
            val p = slot.spring.value.coerceIn(0f, 1f)
            val alpha = (1f - p).coerceIn(0f, 1f)
            if (alpha <= 0f) continue
            val dy = p * charFallPx
            val scale = 1f - p * CHAR_FALL_SHRINK
            val cx = slot.x + slot.width * 0.5f
            val cy = slot.centerY
            charPaint.alpha = (textBaseAlpha * alpha).toInt()
            val save = canvas.save()
            canvas.translate(cx, cy + dy)
            canvas.scale(scale, scale)
            canvas.translate(-cx, -cy)
            canvas.drawTextRun(slot.chars, 0, slot.len, 0, slot.len, slot.x, slot.baselineY, slot.isRtl, charPaint)
            canvas.restoreToCount(save)
        }
    }

    private fun drawGhost(canvas: Canvas, layout: Layout) {
        val len = length()
        if (len == 0 || selectionStart != len || selectionEnd != len || ghost.isEmpty() && verb.isEmpty()) return
        val line = layout.getLineForOffset(len)
        if (layout.getParagraphDirection(line) != Layout.DIR_LEFT_TO_RIGHT) return
        val fade = if (ghost.isEmpty()) 1f else ghostFade.value.coerceIn(0f, 1f)
        if (fade <= 0f) return
        val baseline = extendedPaddingTop + layout.getLineBaseline(line).toFloat()
        val textEndX = compoundPaddingLeft + layout.getPrimaryHorizontal(len)
        // Glide with the caret while never overlapping the newly typed character.
        val x = maxOf(caretX.value, textEndX) + (1f - fade) * ghostSlidePx
        val clipRight = scrollX + width - compoundPaddingRight
        if (x >= clipRight) return
        ghostPaint.alpha = (ghostBaseAlpha * fade).toInt()
        val save = canvas.save()
        canvas.clipRect(x, scrollY.toFloat(), clipRight.toFloat(), (scrollY + height).toFloat())
        canvas.drawText(ghost, x, baseline, ghostPaint)
        val after = x + ghostPaint.measureText(ghost)
        if (after + ghostPaint.measureText(verb) <= clipRight) {
            ghostPaint.alpha = (ghostBaseAlpha * fade * VERB_ALPHA).toInt()
            canvas.drawText(verb, after, baseline, ghostPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun drawCaret(canvas: Canvas) {
        val alpha = caretBlink.value.coerceIn(0f, 1f)
        if (alpha <= 0f || caretHeight <= 0f) return
        val vx = caretX.velocity
        val speedX = abs(vx)
        val extraX = ((speedX - STRETCH_SPEED_THRESHOLD) * STRETCH_GAIN_X).coerceIn(0f, maxCaretStretchPx)
        val left = if (vx >= 0f) caretX.value - extraX * STRETCH_TRAIL else caretX.value - extraX * STRETCH_LEAD
        val right = if (vx >= 0f) caretX.value + caretWidthPx + extraX * STRETCH_LEAD else caretX.value + caretWidthPx + extraX * STRETCH_TRAIL

        val extraY = ((abs(caretY.velocity) - STRETCH_SPEED_THRESHOLD) * STRETCH_GAIN_Y).coerceIn(0f, maxCaretStretchYPx)
        val top = caretY.value - extraY * 0.5f
        val bottom = caretY.value + caretHeight + extraY * 0.5f

        caretRect.set(left, top, right, bottom)
        caretPaint.alpha = (caretBaseAlpha * alpha).toInt()
        val r = caretWidthPx * 0.5f
        canvas.drawRoundRect(caretRect, r, r, caretPaint)
    }

    private fun clusterEndX(layout: Layout, line: Int, end: Int, textLen: Int): Float {
        if (end == layout.getLineEnd(line) && line < layout.lineCount - 1 && end < textLen) {
            return if (layout.getParagraphDirection(line) == Layout.DIR_LEFT_TO_RIGHT) {
                layout.getLineRight(line)
            } else {
                layout.getLineLeft(line)
            }
        }
        return layout.getPrimaryHorizontal(end)
    }

    /** View-space X where the muted completion begins. */
    private fun ghostStartViewX(): Float {
        val len = length()
        val layoutEnd = layout?.getPrimaryHorizontal(len) ?: 0f
        return maxOf(caretX.value, compoundPaddingLeft + layoutEnd) - scrollX
    }

    /** A tap on the muted rest of the name takes it, sweeping solid from the caret onward. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val len = length()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                touchOnGhost = ghost.isNotEmpty() && len > 0 &&
                    selectionStart == len && selectionEnd == len &&
                    event.x > ghostStartViewX()
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchOnGhost && (abs(event.x - touchDownX) > touchSlop || abs(event.y - touchDownY) > touchSlop)) {
                    touchOnGhost = false
                }
            }
            MotionEvent.ACTION_UP -> {
                if (touchOnGhost && ghost.isNotEmpty() && len > 0 && event.x > ghostStartViewX()) {
                    touchOnGhost = false
                    cancelLongPress()
                    val completion = ghost
                    feel(Haptic.Do)
                    nextInsertIsCompletionAccept = true
                    append(completion)
                    setSelection(length())
                    return true
                }
                touchOnGhost = false
            }
            MotionEvent.ACTION_CANCEL -> touchOnGhost = false
        }
        return super.onTouchEvent(event)
    }

    private companion object {
        const val MAX_LINES = 5
        const val PRECISION = 0.002f
        const val CARET_PRECISION = 0.15f
        const val OPAQUE = 255
        const val POOL_SIZE = 8
        const val INITIAL_TEXT_CAP = 64

        /** Maximum UTF-16 code units stored for one falling grapheme cluster (covers ZWJ emoji). */
        const val MAX_CLUSTER_CHARS = 16

        /** Maximum characters animated in a left-to-right paste/completion sweep. */
        const val MAX_SWEEP_CLUSTERS = 24

        /** Small multi-character deletions up to this many clusters fall cleanly; larger cuts clear at once. */
        const val MAX_RANGE_FALL_CLUSTERS = 8

        /** Caret geometry (dp) and velocity-stretch tuning. */
        const val CURSOR_WIDTH_DP = 2f
        const val CARET_MAX_STRETCH_X_DP = 5.5f
        const val CARET_MAX_STRETCH_Y_DP = 2.5f
        const val STRETCH_SPEED_THRESHOLD = 140f
        const val STRETCH_GAIN_X = 0.0045f
        const val STRETCH_GAIN_Y = 0.0025f
        const val STRETCH_TRAIL = 0.72f
        const val STRETCH_LEAD = 0.28f
        const val CARET_ASCENT_FACTOR = 0.92f
        const val CARET_DESCENT_FACTOR = 0.65f

        /** Arriving/leaving character displacement (dp) and focus scale. */
        const val CHAR_RISE_DP = 4.5f
        const val CHAR_FALL_DP = 6.5f
        const val CHAR_SCALE_FROM = 0.86f
        const val CHAR_FALL_SHRINK = 0.18f
        const val ALPHA_RAMP = 1.25f

        /** What Enter does is said quieter still than the rest of the name. */
        private const val VERB_ALPHA = 0.7f

        /** Inline completion horizontal glide (dp) and swap fade floor. */
        const val GHOST_SLIDE_DP = 5f
        const val COMPLETION_SWAP_FLOOR = 0.35f

        /** Soft idle blink cadence: zero redraws during the lit/dim holds. */
        const val BLINK_PAUSE_MS = 680L
        const val BLINK_LIT_HOLD_MS = 560L
        const val BLINK_DIM_HOLD_MS = 420L
        const val BLINK_DIM_ALPHA = 0.16f

        /** dp above and below the text, so wrapped lines don't touch the bar's edges. */
        const val LINE_PAD_DP = 8f
    }
}
