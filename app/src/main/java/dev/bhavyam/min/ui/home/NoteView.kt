package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.text.LineBreaker
import android.os.Bundle
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.settings.MotionSetting
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Backdrop
import dev.bhavyam.min.ui.common.Defocus
import dev.bhavyam.min.ui.common.Themed
import kotlin.math.abs
import kotlin.math.roundToInt

/** Something min itself has to say: a line, what more there is to it, the one thing to do about it, and what "no" means. */
class Note(val title: String, val detail: String, val action: String, val run: () -> Unit, val no: String = "Later", val later: () -> Unit)

/**
 * min speaking. Home melts away behind one line, said in big letters, and the line's full stop drops out
 * of it and lands between two words: slid onto one of them, it does that (touching the word sends it
 * there). While something is under way the same dot shows how far it is. A touch anywhere else lets home
 * come back, for now.
 */
@SuppressLint("ViewConstructor")
class NoteView(context: Context, private val settings: SettingsStore, home: Backdrop, layers: List<View>) : View(context), Themed {

    private val behind = home.claim()
    private val over = layers.map { Defocus(it, Globals.Motion.RECEDE_BLUR * resources.displayMetrics.density) }
    private var theme: Theme? = null

    private var note: Note? = null
    var isShowing = false
        private set

    /** What is under way, once it is: the words for it, in place of the two there were. */
    private var underWay: String? = null

    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val wordPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var title: StaticLayout? = null
    private var detail: StaticLayout? = null

    private var left = 0f
    private var right = 0f
    private var trackY = 0f
    private var bottom = 0f

    /** 0 home as it is … 1 melted, the line said. */
    private val presence = Spring(PRECISION) { p ->
        val c = p.coerceIn(0f, 1f)
        behind.set(c)
        for (i in over.indices) over[i].set(c)
        invalidate()
        if (p <= 0f && !isShowing) visibility = GONE
    }

    /** The full stop: 0 at the end of the line … 1 down between the words. */
    private val drop = Spring(PRECISION) { invalidate() }

    /** Where the dot is between them: −1 on the left word, 0 in the middle, 1 on the right one. */
    private val slide = Spring(PRECISION) {
        tick()
        invalidate()
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var downAt = 0f
    private var holding = false
    private var sliding = false
    private var chosen = 0
    private var felt = 0

    private val fall = Runnable { drop.animateTo(1f, spec(SettingsRegistry.POPUP_MOTION)) }

    /** Left alone, the dot leans towards what it could do and rolls back: it can be moved. */
    private val nudge = object : Runnable {
        override fun run() {
            if (!isShowing || underWay != null || chosen != 0) return
            if (!holding && !slide.isRunning) slide.animateTo(0f, spec(SettingsRegistry.CONTROL_MOTION), NUDGE)
            postDelayed(this, NUDGE_MS)
        }
    }

    init {
        visibility = GONE
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val edge = Globals.Space.EDGE * resources.displayMetrics.density
            left = bars.left + edge
            right = bars.right + edge
            bottom = bars.bottom.toFloat()
            lay()
            insets
        }
    }

    private fun spec(motion: MotionSetting) = settings.spring(motion)

    fun show(note: Note) {
        this.note = note
        underWay = null
        chosen = 0
        felt = 0
        contentDescription = listOf(note.title, note.detail).filter { it.isNotEmpty() }.joinToString(". ")
        lay()
        slide.snapTo(0f)
        drop.snapTo(0f)
        removeCallbacks(fall)
        removeCallbacks(nudge)
        postDelayed(fall, FALL_MS)
        postDelayed(nudge, FALL_MS + NUDGE_MS)
        if (!isShowing) feel(Haptic.Open)
        isShowing = true
        visibility = VISIBLE
        presence.animateTo(1f, spec(SettingsRegistry.OVERLAY_MOTION))
        invalidate()
    }

    /** What it was about is under way, [share] of it done. */
    fun say(words: String, share: Float) {
        if (!isShowing) return
        underWay = words
        contentDescription = words
        slide.animateTo(share * 2f - 1f, spec(SettingsRegistry.MOVE_MOTION))
    }

    /** Home comes back, for now. */
    fun hide() {
        if (!isShowing) return
        isShowing = false
        removeCallbacks(fall)
        removeCallbacks(nudge)
        presence.animateTo(0f, spec(SettingsRegistry.OVERLAY_MOTION))
    }

    /** The answer is no: it isn't said again. */
    fun putOff() {
        if (!isShowing) return
        // Away first: what "no" leads to may have something to say itself.
        hide()
        note?.later?.invoke()
    }

    /** Gone at once (the launcher went to the background). */
    fun reset() {
        isShowing = false
        removeCallbacks(fall)
        removeCallbacks(nudge)
        presence.snapTo(0f)
    }

    // ---------------------------------------------------------------- drawing

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        titlePaint.typeface = theme.strong
        titlePaint.textSize = theme.em(TITLE)
        titlePaint.letterSpacing = TITLE_TRACKING
        titlePaint.color = theme.text
        detailPaint.typeface = theme.regular
        detailPaint.textSize = theme.em(Globals.Type.RESULT)
        detailPaint.color = theme.text
        wordPaint.textSize = theme.em(WORD)
        wordPaint.color = theme.text
        dotPaint.color = theme.text
        lay()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = lay()

    private fun lay() {
        val note = note ?: return
        val wide = minOf(width - left - right, Globals.Space.CONTENT_MAX_WIDTH * resources.displayMetrics.density).toInt()
        if (wide <= 0) return
        // The full stop is the dot's own, so room is kept for it at the end of a line.
        title = StaticLayout.Builder.obtain(note.title, 0, note.title.length, titlePaint, (wide - 2 * dotRest()).toInt())
            .setLineSpacing(0f, TITLE_LEADING).setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED).build()
        detail = note.detail.takeIf { it.isNotEmpty() }?.let {
            StaticLayout.Builder.obtain(it, 0, it.length, detailPaint, (wide * DETAIL_WIDTH).toInt()).setLineSpacing(0f, DETAIL_LEADING).build()
        }
        trackY = height - bottom - TRACK_UP * height
    }

    /** The dot as a full stop, and as something to take hold of. */
    private fun dotRest() = titlePaint.textSize * FULL_STOP
    private fun dotHeld() = titlePaint.textSize * HANDLE

    override fun onDraw(canvas: Canvas) {
        val t = theme ?: return
        val title = title ?: return
        val p = presence.value.coerceIn(0f, 1f)
        if (p <= 0f) return
        canvas.drawColor(Theme.withAlpha(t.bg, p * SCRIM))
        val rise = (1f - presence.value) * titlePaint.textSize * RISE
        val top = height * TITLE_AT - title.height / 2f
        titlePaint.alpha = (p * OPAQUE).toInt()
        canvas.save()
        canvas.translate(left, top + rise)
        title.draw(canvas)
        canvas.restore()
        detail?.let {
            detailPaint.alpha = (p * p * Globals.Alpha.LABEL * OPAQUE).toInt()
            canvas.save()
            canvas.translate(left, top + title.height + titlePaint.textSize * DETAIL_GAP + rise * 2f)
            it.draw(canvas)
            canvas.restore()
        }
        drawTrack(canvas, p)
        // The dot: out of the end of the line, down between the words.
        val last = title.lineCount - 1
        val fromX = left + title.getLineRight(last) + dotRest() * 1.7f
        val fromY = top + rise + title.getLineBaseline(last) - dotRest()
        val d = drop.value
        val toX = middle() + slide.value * reach()
        val r = dotRest() + (dotHeld() - dotRest()) * d.coerceIn(0f, 1.2f)
        dotPaint.alpha = (p * OPAQUE).toInt()
        canvas.drawCircle(fromX + (toX - fromX) * d.coerceIn(0f, 1f), fromY + (trackY - fromY) * d, r, dotPaint)
    }

    private fun middle() = width / 2f

    /** How far from the middle the dot goes to be on a word. */
    private fun reach() = (width - left - right) / 2f - dotHeld()

    /** The two words, each growing bolder as the dot comes to it and the other fading, and the marks the dot rolls over between them; or what is under way. */
    private fun drawTrack(canvas: Canvas, p: Float) {
        val t = theme ?: return
        val note = note ?: return
        val here = p * drop.value.coerceIn(0f, 1f)
        if (here <= 0f) return
        val at = slide.value
        for (i in -MARKS..MARKS) {
            val x = i / (MARKS + 1f)
            val passed = underWay != null && x <= at
            dotPaint.alpha = (here * OPAQUE * if (passed) 1f else MARK).toInt()
            canvas.drawCircle(middle() + x * reach(), trackY, dotHeld() * MARK_SIZE, dotPaint)
        }
        val base = trackY + dotHeld() + wordPaint.textSize * WORD_DOWN
        val said = underWay
        if (said != null) {
            wordPaint.typeface = t.strong
            wordPaint.textAlign = Paint.Align.CENTER
            wordPaint.alpha = (here * OPAQUE).toInt()
            canvas.drawText(said, middle(), base, wordPaint)
            return
        }
        for (side in SIDES) {
            val near = (at * side).coerceIn(-1f, 1f)
            // Doing it is the bolder of the two to begin with.
            val rest = if (side > 0) 1f else Globals.Alpha.LABEL
            wordPaint.typeface = t.fonts.typeface(t.tokens.font, (WORD_WEIGHT + near.coerceAtLeast(0f) * WORD_BOLDER).roundToInt() / WEIGHT_STEP * WEIGHT_STEP)
            wordPaint.textAlign = if (side < 0) Paint.Align.LEFT else Paint.Align.RIGHT
            wordPaint.alpha = (here * OPAQUE * (rest + near * if (near > 0f) 1f - rest else rest * FADES)).toInt()
            canvas.drawText(if (side < 0) note.no else note.action, if (side < 0) left else width - right, base, wordPaint)
        }
    }

    // ---------------------------------------------------------------- the finger

    /** A mark passed under the dot. */
    private fun tick() {
        val now = (slide.value * (MARKS + 1)).roundToInt()
        if (now == felt) return
        felt = now
        if (holding) feel(Haptic.Step)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isShowing) return false
        if (underWay != null || chosen != 0) {
            // It goes on by itself; home can be had back meanwhile.
            if (e.actionMasked == MotionEvent.ACTION_UP && underWay != null) hide()
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
                downX = e.x
                holding = e.y > trackY - GRASP * height
                sliding = false
                if (holding) slide.stop()
                downAt = slide.value
            }
            MotionEvent.ACTION_MOVE -> if (holding) {
                velocity?.addMovement(e)
                if (!sliding && abs(e.x - downX) > touchSlop) {
                    sliding = true
                    downX = e.x
                }
                if (sliding) {
                    val to = downAt + (e.x - downX) / reach()
                    val was = abs(slide.value) >= COMMITS
                    slide.snapTo(if (abs(to) <= 1f) to else (if (to > 0f) 1f else -1f) * (1f + rubberBand(abs(to) - 1f, 1f, Globals.Motion.RUBBER_BAND)))
                    if ((abs(slide.value) >= COMMITS) != was) feel(if (was) Haptic.Disarm else Haptic.Arm)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tracker = velocity
                tracker?.computeCurrentVelocity(MILLIS_PER_SECOND)
                val speed = (tracker?.xVelocity ?: 0f) / reach()
                tracker?.recycle()
                velocity = null
                val held = holding
                holding = false
                when {
                    e.actionMasked == MotionEvent.ACTION_CANCEL -> slide.animateTo(0f, spec(SettingsRegistry.MOVE_MOTION))
                    sliding && (abs(slide.value) >= COMMITS || abs(speed) > THROWN && speed * slide.value > 0f) -> choose(if (slide.value > 0f) 1 else -1, speed)
                    sliding -> slide.animateTo(0f, spec(SettingsRegistry.MOVE_MOTION), speed)
                    held && abs(e.x - middle()) > dotHeld() * 2f -> choose(if (e.x > middle()) 1 else -1, 0f)
                    held -> slide.animateTo(0f, spec(SettingsRegistry.CONTROL_MOTION), NUDGE)
                    else -> hide()
                }
            }
        }
        return true
    }

    /** The dot goes onto the word, and that is the answer. */
    private fun choose(side: Int, speed: Float) {
        val note = note ?: return
        chosen = side
        feel(Haptic.Do)
        slide.onRest = {
            slide.onRest = null
            chosen = 0
            if (side > 0) note.run() else putOff()
        }
        slide.animateTo(side.toFloat(), spec(SettingsRegistry.MOVE_MOTION), speed)
    }

    // ---------------------------------------------------------------- for who can't see it

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        val note = note ?: return
        if (underWay != null) return
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, note.action))
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_DISMISS, note.no))
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_CLICK -> { choose(1, 0f); true }
        AccessibilityNodeInfo.ACTION_DISMISS -> { choose(-1, 0f); true }
        else -> super.performAccessibilityAction(action, arguments)
    }

    private companion object {
        const val PRECISION = 0.001f
        const val OPAQUE = 255
        const val MILLIS_PER_SECOND = 1000
        val SIDES = intArrayOf(-1, 1)

        /** Sizes in em of the reading size: the line, and the two words. */
        const val TITLE = 2.7f
        const val WORD = 1.375f
        const val TITLE_TRACKING = -0.03f
        const val TITLE_LEADING = 0.98f
        const val DETAIL_LEADING = 1.2f
        const val DETAIL_WIDTH = 0.86f

        // In shares of the line's text size: the dot as its full stop and as a handle, how far the line rises, the space under it.
        const val FULL_STOP = 0.085f
        const val HANDLE = 0.36f
        const val RISE = 0.6f
        const val DETAIL_GAP = 0.45f

        // In shares of the screen's height: where the line stands, how far up the words are, and how far above them a finger takes hold.
        const val TITLE_AT = 0.4f
        const val TRACK_UP = 0.16f
        const val GRASP = 0.09f

        /** How much of the background colour covers melted home: enough for big letters. */
        const val SCRIM = 0.5f

        /** The marks on either side of the middle, how strong, and their size next to the dot. */
        const val MARKS = 5
        const val MARK = 0.3f
        const val MARK_SIZE = 0.1f

        const val WORD_DOWN = 1.7f
        const val WORD_WEIGHT = 500
        const val WORD_BOLDER = 300f
        const val WEIGHT_STEP = 20

        /** How much of a word goes as the dot rolls away from it. */
        const val FADES = 0.7f

        /** Past this share of the way, or thrown this fast (ways a second), letting go is the answer. */
        const val COMMITS = 0.6f
        const val THROWN = 2.5f

        /** The dot falls once the line has been read, and leans every so often. */
        const val FALL_MS = 520L
        const val NUDGE_MS = 2600L
        const val NUDGE = 3.2f
    }
}
