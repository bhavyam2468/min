package dev.bhavyam.min.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.text.TextPaint
import android.text.format.DateFormat
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.clock.ClockRoll
import dev.bhavyam.min.clock.ClockSpec
import dev.bhavyam.min.clock.ClockText
import dev.bhavyam.min.clock.LineGap
import dev.bhavyam.min.clock.Field
import dev.bhavyam.min.clock.Piece
import dev.bhavyam.min.clock.Tone
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * The clock: lines of pieces ([ClockSpec]), each at its own size, weight and tone, sharing a
 * baseline per line, every line aligned to the side of home the clock is anchored to. Pieces are a
 * word space apart (none for a [tight][dev.bhavyam.min.clock.Piece.tight] one), and letter spacing
 * opens those gaps as it opens the gaps between letters; pieces are spaced by their ink, so a large
 * glyph's overhang never runs into its neighbour, and no gap ever closes to nothing. A colon or a
 * dot between digits sits centred on the line's tallest digits; a comma or full stop keeps its
 * baseline.
 *
 * On a live minute tick while visible, only the characters that changed roll (the old rises out,
 * the new rises in through soft vertical edges) while the rest of each line glides to its new
 * anchor-relative position (`9:59 → 10:00`, midnight day/date/month). When the screen was off, the
 * clock is edited, or animations are disabled, updates snap immediately and idle frames draw with
 * no extra shaders or allocations.
 *
 * The editor reads its pieces through [pieceCount], [pieceAt], [pieceBounds], [gapAt] and
 * [slotAt]; a piece is named by its index in reading order.
 */
class ClockView(context: Context) : View(context), Themed {

    /** Which side lines align to: the anchor column (0 left · 1 centre · 2 right) home placed the clock in. */
    var column = 0
        set(value) {
            if (field == value) return
            field = value
            finishRoll()
            place()
            invalidate()
        }

    private val power = context.getSystemService(PowerManager::class.java)
    private var theme: Theme? = null
    private var spec = ClockSpec(emptyList())

    // one entry per piece, in reading order
    private var count = 0
    private var lineOf = IntArray(0)
    private var indexOf = IntArray(0)
    private var texts = arrayOf<String>()
    private var prevTexts = arrayOf<String>()
    private val paints = ArrayList<TextPaint>()
    private var pieceX = FloatArray(0)
    private var pieceW = FloatArray(0)
    private var pieceRelX = FloatArray(0)
    private var prevPieceRelX = FloatArray(0)
    private var pieceAscent = FloatArray(0)
    private var pieceDescent = FloatArray(0)
    private var pieceTone = IntArray(0)
    private var pieceBaseAlpha = IntArray(0)
    /** Where the space before each piece starts, and how wide it is. */
    private var gapX = FloatArray(0)
    private var gapW = FloatArray(0)
    private var pieceDy = FloatArray(0)
    private var prevPieceDy = FloatArray(0)
    private var tight = BooleanArray(0)

    // rolling state (pre-allocated per piece, zero allocations in onDraw)
    private var diffs = emptyArray<ClockRoll.Diff>()
    private var oldCharX = emptyArray<FloatArray>()
    private var newCharX = emptyArray<FloatArray>()
    private var rollSlotStart = IntArray(0)
    private var rollSlotCount = IntArray(0)
    private var totalRollSlots = 0
    private var rolling = false

    private val rollPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val gradMatrix = Matrix()
    private val toneShaders = arrayOfNulls<LinearGradient>(TONE_COUNT)
    private val roll = Spring(ROLL_PRECISION) { invalidate() }.also {
        it.snapTo(1f)
        it.onRest = {
            if (rolling) {
                rolling = false
                invalidate()
            }
        }
    }

    // one entry per line
    private var lineW = FloatArray(0)
    private var lineOffset = FloatArray(0)
    private var baseline = FloatArray(0)
    private var lineTop = FloatArray(0)
    private var lineBottom = FloatArray(0)

    private val fm = Paint.FontMetrics()
    private val ink = Rect()
    private val description = StringBuilder()
    private var contentW = 0f
    private var contentH = 0f

    private var lastRefreshAt: LocalDateTime? = null
    private var windowVisible = false

    private val ticker = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refresh(isTick = intent.action == Intent.ACTION_TIME_TICK)
        }
    }

    val pieceCount get() = count

    fun lineOfPiece(k: Int) = lineOf[k]
    fun indexOfPiece(k: Int) = indexOf[k]

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        spec = theme.tokens.clock
        finishRoll()
        restyle(theme)
        refresh(isTick = false)
    }

    /** Sizes, typefaces, colours and spacing for every piece. */
    private fun restyle(theme: Theme) {
        val t = theme.tokens
        val lines = spec.lines
        count = lines.sumOf { it.size }
        if (lineOf.size != count) {
            lineOf = IntArray(count)
            indexOf = IntArray(count)
            texts = Array(count) { "" }
            prevTexts = Array(count) { "" }
            pieceX = FloatArray(count)
            pieceW = FloatArray(count)
            pieceRelX = FloatArray(count)
            prevPieceRelX = FloatArray(count)
            pieceAscent = FloatArray(count)
            pieceDescent = FloatArray(count)
            pieceTone = IntArray(count)
            pieceBaseAlpha = IntArray(count)
            gapX = FloatArray(count)
            gapW = FloatArray(count)
            pieceDy = FloatArray(count)
            prevPieceDy = FloatArray(count)
            tight = BooleanArray(count)
            diffs = Array(count) { ClockRoll.Diff() }
            oldCharX = Array(count) { FloatArray(INITIAL_CHAR_CAP) }
            newCharX = Array(count) { FloatArray(INITIAL_CHAR_CAP) }
            rollSlotStart = IntArray(count)
            rollSlotCount = IntArray(count)
        }
        if (lineW.size != lines.size) {
            lineW = FloatArray(lines.size)
            lineOffset = FloatArray(lines.size)
            baseline = FloatArray(lines.size)
            lineTop = FloatArray(lines.size)
            lineBottom = FloatArray(lines.size)
        }
        while (paints.size < count) paints += TextPaint(Paint.ANTI_ALIAS_FLAG)
        val font = if (spec.font in 0 until Fonts.ALL.size) spec.font else t.font
        val biggest = spec.pieces.maxOfOrNull { ClockSpec.SIZE_RAMP[it.step] } ?: 1f
        toneShaders[Tone.Muted.ordinal] = softEdgeShader(theme.muted)
        toneShaders[Tone.Text.ordinal] = softEdgeShader(theme.text)
        toneShaders[Tone.Accent.ordinal] = softEdgeShader(theme.primary.ink)
        var k = 0
        for ((i, line) in lines.withIndex()) {
            for ((j, p) in line.withIndex()) {
                lineOf[k] = i
                indexOf[k] = j
                style(paints[k], theme, font, p, ClockSpec.letterSpacing(spec.tracking, ClockSpec.SIZE_RAMP[p.step] / biggest))
                pieceTone[k] = p.tone.ordinal
                pieceBaseAlpha[k] = Color.alpha(paints[k].color)
                tight[k] = p.tight
                k++
            }
        }
    }

    private fun softEdgeShader(color: Int): LinearGradient {
        val rgb = color and RGB_MASK
        val solid = rgb or OPAQUE_MASK
        return LinearGradient(
            0f, 0f, 0f, 1f,
            intArrayOf(rgb, solid, solid, rgb),
            floatArrayOf(0f, SOFT_EDGE, 1f - SOFT_EDGE, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun style(paint: TextPaint, theme: Theme, font: Int, p: Piece, tracking: Float) {
        val w = (spec.weight + p.weight * WEIGHT_STEP).toInt().coerceIn(WEIGHT_MIN, WEIGHT_MAX)
        paint.typeface = theme.fonts.typeface(font, w)
        paint.textSize = theme.em(theme.tokens.clockSize * ClockSpec.SIZE_RAMP[p.step])
        paint.letterSpacing = tracking
        paint.color = when (p.tone) {
            Tone.Muted -> theme.muted
            Tone.Text -> theme.text
            Tone.Accent -> theme.primary.ink
        }
    }

    private val weather = (context.applicationContext as? MinApp)?.weather
    private val onWeather = { refresh(isTick = true) }

    /** New text for the current minute, rolling changed characters on a live tick or snapping otherwise. */
    private fun refresh(isTick: Boolean) {
        if (theme == null) return
        val now = LocalDateTime.now()
        val elapsed = lastRefreshAt?.let { abs(Duration.between(it, now).seconds) } ?: Long.MAX_VALUE
        val wasVisible = windowVisible
        val animate = ClockRoll.shouldAnimate(
            isTick = isTick,
            isVisible = isShown,
            wasVisible = wasVisible,
            isInteractive = power?.isInteractive != false,
            elapsedSeconds = elapsed,
        )

        // Snapshot previous text and anchor-relative positions before overwriting.
        for (k in 0 until count) {
            prevTexts[k] = texts[k]
            prevPieceRelX[k] = pieceRelX[k]
            prevPieceDy[k] = pieceDy[k]
        }

        val is24 = DateFormat.is24HourFormat(context)
        val locale = resources.configuration.locales[0]
        var k = 0
        var anyTextChanged = false
        for (line in spec.lines) {
            for (p in line) {
                val next = ClockText.piece(p, now, is24, locale, if (p.field == Field.Weather) weather?.at(p.text) else null)
                if (next != texts[k]) anyTextChanged = true
                texts[k] = next
                k++
            }
        }
        lastRefreshAt = now

        val prevContentW = contentW
        val prevContentH = contentH
        measureAll()
        updateContentDescription()

        if (animate && anyTextChanged && count > 0) {
            prepareRoll()
        } else {
            finishRoll()
        }

        if (contentW != prevContentW || contentH != prevContentH || !isLaidOut) {
            requestLayout()
        }
        invalidate()
    }

    private fun prepareRoll() {
        var total = 0
        // Measure diffs and character x positions once on tick (never during onDraw).
        for (k in 0 until count) {
            val old = prevTexts[k]
            val curr = texts[k]
            diffs[k].compute(old, curr)
            if (diffs[k].hasChange) {
                oldCharX[k] = measureCharOffsets(old, paints[k], oldCharX[k])
                newCharX[k] = measureCharOffsets(curr, paints[k], newCharX[k])
                val oldCp = ClockRoll.codePointCount(old, diffs[k].oldChangedStart, diffs[k].oldChangedEnd)
                val newCp = ClockRoll.codePointCount(curr, diffs[k].newChangedStart, diffs[k].newChangedEnd)
                rollSlotCount[k] = max(oldCp, newCp)
                total += rollSlotCount[k]
            } else {
                rollSlotCount[k] = 0
            }
        }
        // Assign stagger right-to-left so rightmost digits (minutes) lead and left pieces follow.
        var cursor = total
        for (k in 0 until count) {
            cursor -= rollSlotCount[k]
            rollSlotStart[k] = cursor
        }
        totalRollSlots = total
        if (total == 0) {
            finishRoll()
            return
        }
        rolling = true
        roll.snapTo(0f)
        roll.animateTo(1f, rollSpring())
    }

    private fun rollSpring(): SpringSpec {
        val settings = (context.applicationContext as? MinApp)?.settings
        return settings?.spring(SettingsRegistry.OVERLAY_MOTION)
            ?: SpringSpec(Globals.Motion.OVERLAY_STIFFNESS, 1f - Globals.Motion.OVERLAY_BOUNCE)
    }

    private fun finishRoll() {
        rolling = false
        totalRollSlots = 0
        roll.snapTo(1f)
    }

    private fun measureCharOffsets(text: String, paint: TextPaint, reuse: FloatArray): FloatArray {
        val need = text.length + 1
        val out = if (reuse.size >= need) reuse else FloatArray(need)
        out[0] = 0f
        for (i in 1..text.length) out[i] = paint.measureText(text, 0, i)
        return out
    }

    private fun updateContentDescription() {
        description.setLength(0)
        for (k in 0 until count) {
            val s = texts[k]
            if (s.isEmpty()) continue
            if (description.isNotEmpty() && !tight[k]) description.append(' ')
            description.append(s)
        }
        contentDescription = description.toString()
    }

    private fun measureAll() {
        val lines = spec.lines
        val leading = ClockSpec.LEADING[spec.leading]
        val biggest = (0 until count).maxOfOrNull { paints[it].textSize } ?: 0f
        var k = 0
        var bottom = 0f
        contentW = 0f
        // of the line above: how far its ink hangs, its text size, and whether it tells the time
        var hangs = 0f
        var sizeAbove = 0f
        var timeAbove = false
        for (i in lines.indices) {
            var x = 0f
            var ascent = 0f
            var descent = 0f
            var stands = 0f
            var hanging = 0f
            var size = 0f
            var isTime = false
            val first = k
            val middle = digitMiddle(first, lines[i].size)
            for (j in lines[i].indices) {
                gapX[k] = x
                gapW[k] = 0f
                if (j > 0 && texts[k].isNotEmpty()) {
                    // a word space at the smaller neighbour's size (none when tight), plus letter
                    // spacing; only what is big and closed up may come so near that it touches
                    val smaller = if (paints[k - 1].textSize < paints[k].textSize) paints[k - 1] else paints[k]
                    val space = if (tight[k]) 0f else smaller.measureText(SPACE)
                    val least = if (smaller.letterSpacing < CLOSED_UP) CLOSEST_EM else MIN_GAP_EM
                    gapW[k] = space + smaller.textSize * max(smaller.letterSpacing, least)
                    x += gapW[k]
                }
                x += inkLead(texts[k], paints[k])
                pieceX[k] = x
                pieceW[k] = inkAdvance(texts[k], paints[k])
                pieceDy[k] = centring(texts[k], paints[k], middle)
                x += pieceW[k]
                paints[k].getFontMetrics(fm)
                pieceAscent[k] = -fm.ascent
                pieceDescent[k] = fm.descent
                ascent = max(ascent, -fm.ascent)
                descent = max(descent, fm.descent)
                // Measured on fixed letters, not on what it says now, so nothing shifts as time passes.
                val worded = texts[k].any(Char::isLetter)
                paints[k].getTextBounds(if (worded) TALL_AND_DEEP else DIGIT, 0, if (worded) TALL_AND_DEEP.length else DIGIT.length, ink)
                stands = max(stands, -ink.top.toFloat())
                hanging = max(hanging, ink.bottom.toFloat())
                size = max(size, paints[k].textSize)
                isTime = isTime || lines[i][j].field == Field.Hour || lines[i][j].field == Field.Minute
                k++
            }
            lineW[i] = x
            contentW = max(contentW, x)
            // the first line keeps its full ascent and the last its full descent, so nothing clips
            baseline[i] = if (i == 0) ascent else {
                val overlap = LineGap.mayOverlap(timeAbove, sizeAbove, isTime, size, biggest)
                baseline[i - 1] + LineGap.pitch(bottom - baseline[i - 1] + ascent * leading, overlap, hangs, stands, minOf(sizeAbove, size))
            }
            hangs = hanging
            sizeAbove = size
            timeAbove = isTime
            lineTop[i] = bottom
            bottom = baseline[i] + if (i == lines.lastIndex) descent else descent * leading
            lineBottom[i] = bottom
        }
        contentH = bottom
        place()
    }

    /** How far a glyph's ink reaches left of where it's drawn (a large italic's overhang), to make room for. */
    private fun inkLead(text: String, paint: TextPaint): Float {
        if (text.isEmpty()) return 0f
        paint.getTextBounds(text, 0, text.length, ink)
        return max(0f, -ink.left.toFloat())
    }

    /** A piece's width: its advance, or its ink if that reaches further. */
    private fun inkAdvance(text: String, paint: TextPaint): Float {
        if (text.isEmpty()) return 0f
        val advance = paint.measureText(text)
        paint.getTextBounds(text, 0, text.length, ink)
        return max(advance, ink.right.toFloat())
    }

    /** The middle of a digit at the line's largest size, above its baseline (negative), for punctuation to centre on. */
    private fun digitMiddle(first: Int, n: Int): Float {
        var tall = first
        for (k in first until first + n) if (paints[k].textSize > paints[tall].textSize) tall = k
        paints[tall].getTextBounds(DIGIT, 0, 1, ink)
        return (ink.top + ink.bottom) / 2f
    }

    /** How far to lift a separator that sits between digits (a colon, a middle dot) so its ink centres on [middle]; anything else keeps its baseline. */
    private fun centring(text: String, paint: TextPaint, middle: Float): Float {
        if (text.isBlank() || text.any { it !in CENTRED && !it.isWhitespace() }) return 0f
        paint.getTextBounds(text, 0, text.length, ink)
        return middle - (ink.top + ink.bottom) / 2f
    }

    /** Each line's x offset for the anchor column, and each piece's anchor-relative x. */
    private fun place() {
        val w = max(contentW, width.toFloat())
        for (i in lineW.indices) lineOffset[i] = when (column) {
            0 -> 0f
            1 -> (w - lineW[i]) / 2f
            else -> w - lineW[i]
        }
        for (k in 0 until count) {
            pieceRelX[k] = ClockRoll.anchorRelX(pieceX[k], lineW[lineOf[k]], column)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = place()

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        val visible = visibility == VISIBLE
        if (visible && !windowVisible) {
            // Returning from screen off or another app: snap to current time without rolling.
            finishRoll()
            refresh(isTick = false)
        } else if (!visible) {
            finishRoll()
        }
        windowVisible = visible
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        weather?.addListener(onWeather)
        windowVisible = windowVisibility == VISIBLE
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(ticker, filter, Context.RECEIVER_NOT_EXPORTED) // system broadcasts still arrive
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(ticker, filter)
        }
        refresh(isTick = false) // minutes may have passed while detached
    }

    override fun onDetachedFromWindow() {
        weather?.removeListener(onWeather)
        finishRoll()
        windowVisible = false
        try {
            context.unregisterReceiver(ticker)
        } catch (_: IllegalArgumentException) {
            // already unregistered
        }
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(resolveSize(ceil(contentW).toInt(), widthMeasureSpec), resolveSize(ceil(contentH).toInt(), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        if (!rolling) {
            for (k in 0 until count) {
                val i = lineOf[k]
                canvas.drawText(texts[k], lineOffset[i] + pieceX[k], baseline[i] + pieceDy[k], paints[k])
            }
            return
        }
        val p = roll.value
        val w = max(contentW, width.toFloat())
        val anchorX = w * (column * 0.5f)
        for (k in 0 until count) {
            val i = lineOf[k]
            val y = baseline[i] + ClockRoll.lerp(prevPieceDy[k], pieceDy[k], p)
            val diff = diffs[k]
            if (!diff.hasChange) {
                val relX = ClockRoll.lerp(prevPieceRelX[k], pieceRelX[k], p)
                canvas.drawText(texts[k], anchorX + relX, y, paints[k])
            } else {
                drawRollingPiece(canvas, k, anchorX, y, p, diff)
            }
        }
    }

    private fun drawRollingPiece(
        canvas: Canvas,
        k: Int,
        anchorX: Float,
        y: Float,
        p: Float,
        diff: ClockRoll.Diff,
    ) {
        val old = prevTexts[k]
        val curr = texts[k]
        val paint = paints[k]
        val oldBase = prevPieceRelX[k]
        val newBase = pieceRelX[k]
        val oldX = oldCharX[k]
        val newX = newCharX[k]

        if (diff.prefix > 0) {
            val relX = ClockRoll.lerp(oldBase, newBase, p)
            canvas.drawText(curr, 0, diff.prefix, anchorX + relX, y, paint)
        }
        if (diff.suffix > 0) {
            val oldSufX = oldBase + oldX[diff.oldChangedEnd]
            val newSufX = newBase + newX[diff.newChangedEnd]
            val relX = ClockRoll.lerp(oldSufX, newSufX, p)
            canvas.drawText(curr, diff.newChangedEnd, curr.length, anchorX + relX, y, paint)
        }

        val ascent = pieceAscent[k]
        val descent = max(pieceDescent[k] * BAND_DESCENT_SCALE, ascent * BAND_MIN_DESCENT)
        val bandTop = y - ascent * BAND_ASCENT_SCALE
        val bandHeight = (y + descent) - bandTop
        val rollDist = ascent * ROLL_TRAVEL_SHARE
        val shader = toneShaders[pieceTone[k]]
        rollPaint.set(paint)
        if (shader != null && bandHeight > 0f) {
            gradMatrix.setScale(1f, bandHeight)
            gradMatrix.postTranslate(0f, bandTop)
            shader.setLocalMatrix(gradMatrix)
            rollPaint.shader = shader
        }

        val baseAlpha = pieceBaseAlpha[k]
        val oldStart = diff.oldChangedStart
        val oldEnd = diff.oldChangedEnd
        val newStart = diff.newChangedStart
        val newEnd = diff.newChangedEnd
        val oldCount = ClockRoll.codePointCount(old, oldStart, oldEnd)
        val newCount = ClockRoll.codePointCount(curr, newStart, newEnd)
        val oldMidLeft = oldBase + oldX[oldStart]
        val oldMidRight = oldBase + oldX[oldEnd]
        val newMidLeft = newBase + newX[newStart]
        val newMidRight = newBase + newX[newEnd]
        val slotBase = rollSlotStart[k]
        val slotSpan = rollSlotCount[k]

        // Outgoing characters roll up and dissolve at the soft top edge.
        var idx = oldStart
        var ord = 0
        while (idx < oldEnd) {
            val step = Character.charCount(Character.codePointAt(old, idx))
            val slot = slotBase + (slotSpan - 1 - ord).coerceAtLeast(0)
            val lp = ClockRoll.charProgress(p, slot, totalRollSlots)
            val a = ClockRoll.outAlpha(lp)
            if (a > MIN_DRAW_ALPHA) {
                val startX = oldBase + oldX[idx]
                val endX = if (oldCount == newCount) {
                    newBase + newX[codePointIndexAt(curr, newStart, ord)]
                } else {
                    ClockRoll.mappedSlotX(ord, oldCount, newMidLeft, newMidRight)
                }
                val clamped = lp.coerceIn(0f, 1f)
                rollPaint.alpha = (baseAlpha * a).toInt()
                canvas.drawText(old, idx, idx + step, anchorX + ClockRoll.lerp(startX, endX, clamped), y - rollDist * clamped, rollPaint)
            }
            idx += step
            ord++
        }

        // Incoming characters rise in from the soft bottom edge.
        idx = newStart
        ord = 0
        while (idx < newEnd) {
            val step = Character.charCount(Character.codePointAt(curr, idx))
            val slot = slotBase + (slotSpan - 1 - ord).coerceAtLeast(0)
            val lp = ClockRoll.charProgress(p, slot, totalRollSlots)
            val a = ClockRoll.inAlpha(lp)
            if (a > MIN_DRAW_ALPHA) {
                val endX = newBase + newX[idx]
                val startX = if (oldCount == newCount) {
                    oldBase + oldX[codePointIndexAt(old, oldStart, ord)]
                } else {
                    ClockRoll.mappedSlotX(ord, newCount, oldMidLeft, oldMidRight)
                }
                rollPaint.alpha = (baseAlpha * a).toInt()
                canvas.drawText(curr, idx, idx + step, anchorX + ClockRoll.lerp(startX, endX, lp), y + rollDist * (1f - lp), rollPaint)
            }
            idx += step
            ord++
        }
        rollPaint.shader = null
    }

    private fun codePointIndexAt(text: String, start: Int, ordinal: Int): Int {
        var idx = start
        var left = ordinal
        while (left > 0 && idx < text.length) {
            idx += Character.charCount(Character.codePointAt(text, idx))
            left--
        }
        return idx
    }

    // ---------------------------------------------------------------- for the editor (view coordinates)

    /** The piece under ([x], [y]), or −1. A narrow piece (a colon) is hit as if it were [TOUCH_MIN] wide. */
    fun pieceAt(x: Float, y: Float): Int {
        val i = lineAtY(y) ?: return -1
        var best = -1
        var bestDist = Float.MAX_VALUE
        val grow = TOUCH_MIN * resources.displayMetrics.density
        for (k in 0 until count) {
            if (lineOf[k] != i) continue
            val pad = max(0f, (grow - pieceW[k]) / 2f)
            val left = lineOffset[i] + pieceX[k] - pad
            val right = lineOffset[i] + pieceX[k] + pieceW[k] + pad
            val d = if (x < left) left - x else if (x > right) x - right else 0f
            if (d < bestDist) {
                bestDist = d
                best = k
            }
        }
        return best
    }

    /**
     * The piece whose leading space is under ([x], [y]), or −1. A narrow piece's widened touch wins
     * over the gap beside it; every gap, even a tight one, stays at least [GAP_TOUCH_MIN] wide to aim at.
     */
    fun gapAt(x: Float, y: Float): Int {
        val i = lineAtY(y) ?: return -1
        val d = resources.displayMetrics.density
        for (k in 0 until count) {
            if (lineOf[k] != i || indexOf[k] == 0 || texts[k].isEmpty()) continue
            val pad = max(0f, (GAP_TOUCH_MIN * d - gapW[k]) / 2f)
            val left = lineOffset[i] + gapX[k] - pad
            if (x < left || x > left + gapW[k] + 2 * pad) continue
            val near = pieceAt(x, y)
            val p = lineOffset[i] + pieceX[near]
            return if (x >= p && x <= p + pieceW[near]) -1 else k
        }
        return -1
    }

    fun pieceBounds(k: Int, out: RectF) {
        val i = lineOf[k]
        val left = lineOffset[i] + pieceX[k]
        out.set(left, lineTop[i], left + pieceW[k], lineBottom[i])
    }

    /**
     * Where a piece dropped at ([x], [y]) would go: [Slot.line], [Slot.index] and whether it starts a
     * new line there. A drop in the top or bottom quarter of a line, or above or below all lines,
     * makes a new line; otherwise it goes between the pieces it lands between. [Slot.caret] is where
     * to draw the marker (a vertical bar between pieces, a horizontal one for a new line).
     */
    fun slotAt(x: Float, y: Float, out: Slot) {
        val n = spec.lines.size
        if (n == 0) {
            out.set(0, 0, true)
            out.caret.set(0f, 0f, max(width.toFloat(), CARET_MIN), 0f)
            return
        }
        if (y < 0f || y > contentH) {
            val top = y < 0f
            out.set(if (top) 0 else n, 0, true)
            val yy = if (top) 0f else contentH
            out.caret.set(0f, yy, max(contentW, CARET_MIN), yy)
            return
        }
        val i = lineAtY(y) ?: 0
        val h = lineBottom[i] - lineTop[i]
        val edge = h * NEW_LINE_BAND
        if (y < lineTop[i] + edge || y > lineBottom[i] - edge) {
            val below = y > lineBottom[i] - edge
            out.set(if (below) i + 1 else i, 0, true)
            val yy = if (below) lineBottom[i] else lineTop[i]
            out.caret.set(lineOffset[i], yy, lineOffset[i] + max(lineW[i], CARET_MIN), yy)
            return
        }
        var index = 0
        var cx = lineOffset[i]
        var best = Float.MAX_VALUE
        var j = 0
        for (k in 0 until count) {
            if (lineOf[k] != i) continue
            val left = lineOffset[i] + pieceX[k]
            val right = left + pieceW[k]
            val dLeft = abs(x - left)
            if (dLeft < best) {
                best = dLeft
                index = j
                cx = left - gapW[k] / 2f
            }
            val dRight = abs(x - right)
            if (dRight < best) {
                best = dRight
                index = j + 1
                cx = right
            }
            j++
        }
        out.set(i, index, false)
        out.caret.set(cx, lineTop[i], cx, lineBottom[i])
    }

    private fun lineAtY(y: Float): Int? {
        if (spec.lines.isEmpty()) return null
        for (i in lineTop.indices) if (y < lineBottom[i]) return i
        return lineTop.lastIndex
    }

    /** A place a piece can go. */
    class Slot {
        var line = 0
        var index = 0
        var newLine = false
        val caret = RectF()

        fun set(line: Int, index: Int, newLine: Boolean) {
            this.line = line
            this.index = index
            this.newLine = newLine
        }
    }

    private companion object {
        /** The least gap between two pieces, in em of the smaller one, whatever the letter spacing. */
        const val MIN_GAP_EM = 0.02f

        /** Letters nearer than this are meant to run together, and so are the pieces then, up to this near. */
        const val CLOSED_UP = -0.05f
        const val CLOSEST_EM = -0.1f

        /** What a separator between digits centres on: a digit's height. */
        const val DIGIT = "0"

        /** Letters as tall and as deep as any the clock says. */
        const val TALL_AND_DEEP = "dgy"

        /** Separators that sit between digits, centred on them rather than on the baseline. */
        const val CENTRED = ":·•∙|"
        const val SPACE = " "

        /** The least width (dp) a piece or a gap is hit as, so a lone colon is easy to take hold of. */
        const val TOUCH_MIN = 36f
        const val GAP_TOUCH_MIN = 16f

        const val WEIGHT_STEP = 100f
        const val WEIGHT_MIN = 100
        const val WEIGHT_MAX = 900
        /** Top and bottom share of a line where a drop starts a new line. */
        const val NEW_LINE_BAND = 0.22f
        const val CARET_MIN = 48f

        const val ROLL_PRECISION = 0.001f
        /** Share of a piece's ascent a rolling character travels vertically. */
        const val ROLL_TRAVEL_SHARE = 0.85f
        /** Soft-fade margin at top and bottom of a rolling character's vertical band. */
        const val SOFT_EDGE = 0.24f
        const val BAND_ASCENT_SCALE = 1.15f
        const val BAND_DESCENT_SCALE = 1.25f
        const val BAND_MIN_DESCENT = 0.35f
        const val MIN_DRAW_ALPHA = 0.004f
        const val INITIAL_CHAR_CAP = 12
        const val TONE_COUNT = 3
        const val RGB_MASK = 0x00FFFFFF
        const val OPAQUE_MASK = -0x1000000
    }
}
