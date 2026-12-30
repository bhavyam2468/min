package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.format.DateUtils
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.Globals
import dev.bhavyam.min.clock.Tone
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.music.LyricLine
import dev.bhavyam.min.music.LyricsSource
import dev.bhavyam.min.music.LyricsState
import dev.bhavyam.min.music.NowPlaying
import dev.bhavyam.min.music.UpNext
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.popup.MenuOption
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The music player of Music Mode home, made of the song's own lyrics (from LRCLIB) and what the phone's
 * media session says is playing, whichever app plays it.
 *
 * Two shapes: a floating widget (aligned like every other block, with no background, in the text's
 * colour, grey or the accent) and, snapped to the bottom row, a thin dock whose surface [HomeView] draws flush to the screen
 * edges ([DockBackdrop]) and whose contents are all centred. Either way the lyrics are on top, and the
 * song's name between its two times comes up below them. A song without lyrics has its name and artist
 * in their place, so the player is as large, and takes the same touches, whatever plays.
 *
 * - Slide up/down scrolls the lyrics (at either end it hands the drag to home: search / widgets).
 * - Tap the current lyric (or anywhere that is not another line) for the song's name and times; tap
 *   another line to seek there; double-tap for the full-screen lyrics.
 * - Hold, then let go: the left side is previous, the right next, the middle play/pause. A faint hint
 *   shows first and fills in once letting go will do it. Let go before that, or slide off it, and
 *   nothing happens; slide back on and it is ready again.
 * - Still held, slide up ([HoldChoice]) for the one more thing that button has: play/pause likes the
 *   song, previous and next show the queue. Its hint comes out of the first, where the player can do it.
 * - Slide sideways to scrub, with a `+00:00` counter that returns to nothing if you slide back.
 */
@SuppressLint("ViewConstructor")
class LyricsView(
    context: Context,
    private val settings: SettingsStore,
    private val nowPlaying: NowPlaying,
    private val lyricsProvider: () -> LyricsSource?,
    private val onOpenViewer: () -> Unit,
    private val onMenu: (List<MenuOption>, View) -> Unit,
    private val onVisibilityChanged: () -> Unit,
) : View(context), Themed {

    private enum class Gesture { NONE, PENDING, SCROLL, SCRUB, HOLD }

    private val d = resources.displayMetrics.density

    /** Whether Music Mode is active on home; when false it stays hidden even as lyrics arrive. */
    var isMusicMode = false
        set(value) {
            if (field == value) return
            field = value
            visibility = if (value) VISIBLE else GONE
            if (value) {
                manualBrowse = false
                pollActiveLine()
            } else {
                removeCallbacks(pollRunnable)
                cancelHold()
                gesture = Gesture.NONE
            }
        }

    /** Snapped to the bottom row: a thin, centred dock whose surface home draws. */
    var isDock = false
        set(value) {
            if (field == value) return
            field = value
            restyle()
        }

    /** Alignment of a floating widget, like every block: 0 left · 1 centre · 2 right. A dock is always centred. */
    var column = 0
        set(value) {
            if (field == value) return
            field = value
            rebuildLayouts()
            invalidate()
        }

    /** In the editor, show a quiet placeholder even without lyrics so the block can be placed. */
    var studioPreview = false
        set(value) {
            if (field == value) return
            field = value
            syncLyrics()
        }

    private var dockLeft = 0f
    private var dockRight = 0f
    private var dockBottom = 0f
    private var dockStrip = 0f

    /**
     * Screen insets the dock stands inside, so nothing sits under a camera cut-out or the gesture bar;
     * [strip] is how much of its bottom answers to the system's gestures rather than the player.
     */
    fun setDockInsets(left: Int, right: Int, bottom: Int, strip: Int) {
        dockStrip = strip.toFloat()
        if (left.toFloat() == dockLeft && right.toFloat() == dockRight && bottom.toFloat() == dockBottom) return
        dockLeft = left.toFloat()
        dockRight = right.toFloat()
        dockBottom = bottom.toFloat()
        restyle()
    }

    // What home paints under a dock.
    private var fill = 0
    private var blur = false
    private var boxRadius = 0f
    val dockFill get() = fill
    val dockBlur get() = blur
    val dockRadius get() = boxRadius

    /** Height of the player itself, without the bottom inset a dock adds. */
    val bodyHeight get() = totalHeight - if (isDock) dockBottom else 0f

    /** Height as a dock standing above a bottom inset of [inset] px. */
    fun dockHeight(inset: Int) = bodyHeight + inset

    /** Always present in Music Mode, so a song without lyrics still has its name and times. */
    val hasContent get() = true

    private var theme: Theme? = null
    private var watching = false
    private var source: LyricsSource? = null

    private var syncedLines: List<LyricLine> = emptyList()
    private var displayTexts: List<String> = emptyList()
    private var isSynced = false
    private var isPlaceholder = false

    /** No lyrics (yet): the song's name and artist stand where they would. */
    private var isNameOnly = false
    private var activeIndex = -1

    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val deltaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val featherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val prevIcon = IconDrawable(Icons.previous)
    private val nextIcon = IconDrawable(Icons.next)
    private val playIcon = IconDrawable(Icons.play)
    private val pauseIcon = IconDrawable(Icons.pause)
    private val heartIcon = IconDrawable(Icons.heart)
    private val queueIcon = IconDrawable(Icons.queue)
    private var hintIcon = playIcon
    private var extraIcon = heartIcon

    private val trackRect = RectF()
    private val fillRect = RectF()

    private var layouts: Array<StaticLayout> = emptyArray()
    private var lineTops = FloatArray(0)
    private var lineCenters = FloatArray(0)
    private var lineHeights = FloatArray(0)
    private var layoutWidth = 0

    // Geometry (px): the name row on top, the lyrics under it.
    private var padX = 0f
    private var footerBaseline = 0f
    private var lyricsBottom = 0f

    /** The row under the lyrics for the name and times: lent to the lyrics while it is empty. */
    private var footerRow = 0f

    /** Where the lyrics end now. */
    private val lyricsEnd get() = lyricsBottom + footerRow * (1f - maxOf(footerPresence.value, scrubPresence.value).coerceIn(0f, 1f))
    private var totalHeight = 0f

    private var fgColor = 0
    private var mutedColor = 0

    /** The hint's icon once its disc is filled with the text colour. */
    private var hintInk = 0

    private var lastTitle = ""
    private var titleWidth = 0f
    private var elapsedText = ""
    private var durationText = ""
    private var lastSecond = -1L
    private var lastLength = -1L
    private var marqueeStart = 0L
    private var deltaText = "+00:00"
    private var targetTimeText = "00:00"
    private var lastDeltaSec = 0L
    private var titleShader: LinearGradient? = null
    private var shaderLeft = 0f
    private var shaderRight = 0f
    private var shaderColor = 0
    private var featherShader: LinearGradient? = null
    private var featherHeight = 0f

    private var drawnCount = 0
    private val drawnIndex = IntArray(MAX_DRAWN)
    private val drawnTop = FloatArray(MAX_DRAWN)
    private val drawnBottom = FloatArray(MAX_DRAWN)

    private val scrollYSpring = Spring(SCROLL_PRECISION) { invalidate() }
    private val focusSpring = Spring(FOCUS_PRECISION) { invalidate() }
    private val scrubPresence = Spring(PRESENCE_PRECISION) { invalidate() }
    private val hintPresence = Spring(PRESENCE_PRECISION) { invalidate() }
    private val hintPop = Spring(PRESENCE_PRECISION) { invalidate() }.also { it.snapTo(1f) }
    /** 0 the hint is only a hint … 1 letting go does it. */
    private val hintArmed = Spring(PRESENCE_PRECISION) { invalidate() }
    private val extraArmed = Spring(PRESENCE_PRECISION) { invalidate() }

    /** 0 the extra hint is still inside the first … 1 out above it. */
    private val hintSpread = Spring(PRESENCE_PRECISION) { invalidate() }
    private val pausedDim = Spring(PRESENCE_PRECISION) { invalidate() }
    /** 0 hidden at rest … 1 shown for 3 s on tap or track change. */
    private val footerPresence = Spring(PRESENCE_PRECISION) { invalidate() }
    private val hideFooter = Runnable { footerPresence.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION)) }

    private var manualBrowse = false
    private val resumeFollow = Runnable {
        manualBrowse = false
        if (isSynced && activeIndex in layouts.indices) focusOn(activeIndex, animate = true)
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()
    private var velocity: VelocityTracker? = null
    private var gesture = Gesture.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var scrollTarget = 0f

    private var scrubBaseMs = 0L
    private var scrubDeltaMs = 0L
    private var scrubCancelled = true

    // The side held: -1 previous, 1 next, 0 (the middle) play/pause.
    private var holdSide = 0
    private var choice = HoldChoice.None
    private var heldX = 0f
    private var heldY = 0f

    /** Whether the player can do what stands above the held button, and whether that is a like it already has. */
    private var hasExtra = false
    private var liked = false
    private val hideHint = Runnable { hintPresence.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION)) }
    private val holdHintRunnable = Runnable {
        if (gesture != Gesture.PENDING) return@Runnable
        gesture = Gesture.HOLD
        // Sliding off the hint is how a hold is taken back, so home must not take that slide for its own.
        parent.requestDisallowInterceptTouchEvent(true)
        removeCallbacks(hideHint)
        hintIcon = iconFor(holdSide)
        extraIcon = if (holdSide == 0) heartIcon else queueIcon
        hasExtra = if (holdSide == 0) nowPlaying.canLike else nowPlaying.canQueue
        liked = holdSide == 0 && hasExtra && nowPlaying.isLiked
        heartIcon.filled = liked
        hintArmed.snapTo(0f)
        extraArmed.snapTo(0f)
        hintSpread.snapTo(0f)
        hintPresence.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        postDelayed(holdArmRunnable, HOLD_ARM_MS - HOLD_HINT_MS)
    }
    private val holdArmRunnable = Runnable {
        hintSpread.animateTo(1f, settings.spring(SettingsRegistry.POPUP_MOTION))
        choose()
    }

    /** What letting go now does, from where the finger is. */
    private fun choose() = pick(HoldChoice.at(heldX / d, heldY / d, hasExtra))

    /** Letting go now does [next]; it is felt and seen as it changes. */
    private fun pick(next: HoldChoice) {
        if (choice == next) return
        feel(if (next == HoldChoice.None) Haptic.Disarm else if (choice == HoldChoice.None) Haptic.Arm else Haptic.Step)
        choice = next
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        hintArmed.animateTo(if (next == HoldChoice.Main) 1f else 0f, spec)
        extraArmed.animateTo(if (next == HoldChoice.Extra) 1f else 0f, spec)
        if (next != HoldChoice.None) popHint()
    }

    private fun popHint() {
        hintPop.snapTo(HINT_POP_START)
        hintPop.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private var pendingTapAction = TAP_NONE
    private var pendingSeekIndex = -1
    private val singleTapCommit = Runnable {
        val action = pendingTapAction
        val idx = pendingSeekIndex
        pendingTapAction = TAP_NONE
        pendingSeekIndex = -1
        when (action) {
            TAP_SHOW_FOOTER -> showFooter()
            TAP_SEEK -> if (idx in syncedLines.indices) {
                feel(Haptic.Do)
                nowPlaying.seekTo(syncedLines[idx].timeMs)
                manualBrowse = false
                focusOn(idx, animate = true)
                showFooter()
            }
        }
    }

    private val onLyricsChanged: () -> Unit = ::syncLyrics
    private val onSongChanged: () -> Unit = {
        val nextTitle = nowPlaying.song?.title.orEmpty()
        if (nextTitle != lastTitle) {
            manualBrowse = false
            removeCallbacks(resumeFollow)
            if (isNameOnly) syncLyrics()
            showFooter()
        }
        updateFooter(force = true)
        pausedDim.animateTo(if (nowPlaying.isPlaying) 0f else 1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        pollActiveLine()
    }
    private val pollRunnable = Runnable { pollActiveLine() }

    private fun iconFor(side: Int) = when {
        side < 0 -> prevIcon
        side > 0 -> nextIcon
        nowPlaying.isPlaying -> pauseIcon
        else -> playIcon
    }

    private fun act(side: Int) = when {
        side < 0 -> nowPlaying.previous()
        side > 0 -> nowPlaying.next()
        else -> nowPlaying.playPause()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachSources()
        syncLyrics()
        updateFooter(force = true)
        pausedDim.snapTo(if (nowPlaying.isPlaying) 0f else 1f)
    }

    override fun onDetachedFromWindow() {
        detachSources()
        velocity?.recycle()
        velocity = null
        cancelTimers()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible == watching) return
        watching = isVisible
        if (isVisible) {
            manualBrowse = false
            updateFooter(force = true)
            pollActiveLine()
        } else {
            removeCallbacks(pollRunnable)
            removeCallbacks(singleTapCommit)
            pendingTapAction = TAP_NONE
            pendingSeekIndex = -1
        }
    }

    private fun attachSources() {
        nowPlaying.addListener(onSongChanged)
        val s = lyricsProvider()
        if (s !== source) {
            source?.removeListener(onLyricsChanged)
            source = s
        }
        source?.addListener(onLyricsChanged)
    }

    private fun detachSources() {
        nowPlaying.removeListener(onSongChanged)
        source?.removeListener(onLyricsChanged)
    }

    private fun cancelTimers() {
        removeCallbacks(pollRunnable)
        removeCallbacks(singleTapCommit)
        removeCallbacks(resumeFollow)
        stopHold()
        removeCallbacks(hideHint)
        removeCallbacks(hideFooter)
    }

    private fun showFooter() {
        removeCallbacks(hideFooter)
        footerPresence.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        postDelayed(hideFooter, FOOTER_SHOW_MS)
    }

    // ------------------------------------------------------------------ look

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        val t = theme.tokens
        val s = t.lyricsSize
        // The lyrics speak in the same typeface as the app names.
        paint.typeface = theme.fonts.typeface(t.font, (t.weight + ACTIVE_WEIGHT_BOOST).toInt().coerceIn(WEIGHT_MIN, WEIGHT_MAX))
        paint.textSize = theme.em(Globals.Type.LYRIC_ACTIVE) * s
        titlePaint.typeface = theme.fonts.typeface(t.font, t.weight.toInt().coerceIn(WEIGHT_MIN, WEIGHT_MAX))
        titlePaint.textSize = theme.em(Globals.Type.NOW_TIME) * s.coerceAtLeast(FOOTER_MIN_SCALE)
        timePaint.typeface = titlePaint.typeface
        timePaint.textSize = titlePaint.textSize
        deltaPaint.typeface = paint.typeface
        deltaPaint.textSize = theme.em(Globals.Type.NOW_ARTIST) * s.coerceAtLeast(FOOTER_MIN_SCALE)
        boxRadius = theme.radiusSurface
        restyle()
    }

    /** Colours, sizes and lines again, after the theme, the dock state or the insets changed. */
    private fun restyle() {
        val th = theme ?: return
        applyColours(th)
        updateMetrics(th)
        rebuildLayouts()
        updateTitleWidth()
        requestLayout()
        invalidate()
    }

    /** The dock wears a background and what reads on it; floating lyrics have none, only a colour of their own. */
    private fun applyColours(th: Theme) {
        blur = false
        fill = 0
        fgColor = th.text
        mutedColor = th.muted
        if (isDock) applyDock(th) else when (th.tokens.lyricsTone) {
            Tone.Text -> Unit
            Tone.Muted -> fgColor = th.muted
            Tone.Accent -> fgColor = th.primary.ink
        }
        trackPaint.color = Theme.withAlpha(fgColor, TRACK_ALPHA)
        fillPaint.color = fgColor
        hintInk = if (Color.alpha(fill) == OPAQUE) fill else th.bg
    }

    private fun applyDock(th: Theme) {
        when (th.tokens.lyricsStyle) {
            STYLE_BLUR -> {
                blur = true
                fill = Theme.withAlpha(th.surface, BLUR_TINT_ALPHA)
            }
            STYLE_SURFACE -> {
                val dark = th.tokens.isDark
                fill = if (dark) Color.BLACK else Color.WHITE
                fgColor = if (dark) Color.WHITE else Color.BLACK
                mutedColor = Theme.withAlpha(fgColor, MUTED_ON_FILL)
            }
            STYLE_ACCENT -> {
                fill = th.primary.color
                fgColor = th.primary.on
                mutedColor = Theme.withAlpha(th.primary.on, MUTED_ON_FILL)
            }
        }
    }

    private fun updateMetrics(th: Theme) {
        val t = th.tokens
        val hs = t.lyricsHeight
        padX = if (isDock) max(dockLeft, dockRight).coerceAtLeast(th.dp(DOCK_PAD_X_DP)) else 0f
        val inset = if (isDock) dockBottom else 0f
        val gap = (if (isDock) DOCK_GAP_DP else FOOTER_GAP_DP) * d
        val lines = if (isDock) DOCK_LINES else FLOAT_LINES
        lyricsBottom = paint.fontSpacing * lines * hs
        footerBaseline = lyricsBottom + gap - timePaint.ascent()
        footerRow = gap + timePaint.fontSpacing
        totalHeight = lyricsBottom + footerRow + inset
    }

    // ------------------------------------------------------------------ lyrics

    /** Re-reads the lyrics source and lays the lines out again when it changed. */
    fun syncLyrics() {
        val s = lyricsProvider()
        if (s !== source && isAttachedToWindow) {
            source?.removeListener(onLyricsChanged)
            source = s
            source?.addListener(onLyricsChanged)
        }
        when (val state = source?.state ?: LyricsState.None) {
            is LyricsState.Synced -> {
                syncedLines = state.lines
                displayTexts = state.lines.map { it.text }
                isSynced = true
                isPlaceholder = false
            }
            is LyricsState.Plain -> {
                syncedLines = emptyList()
                displayTexts = state.lines.filter { it.isNotBlank() }
                isSynced = false
                isPlaceholder = false
            }
            LyricsState.Loading, LyricsState.None -> {
                syncedLines = emptyList()
                isSynced = false
                displayTexts = emptyList()
                isPlaceholder = studioPreview
            }
        }
        isNameOnly = !isPlaceholder && displayTexts.isEmpty()
        if (isPlaceholder) displayTexts = PLACEHOLDER_LINES
        if (isNameOnly) displayTexts = nowPlaying.song?.let { song -> listOf(song.title, song.artist).filter { it.isNotBlank() } } ?: NOTHING_PLAYING
        visibility = if (isMusicMode) VISIBLE else GONE
        manualBrowse = false
        removeCallbacks(resumeFollow)
        theme?.let(::updateMetrics)
        rebuildLayouts()
        if (isSynced && syncedLines.isNotEmpty()) {
            focusOn((source?.indexAt(nowPlaying.position) ?: -1).coerceAtLeast(0), animate = false)
        } else {
            focusOn(0, animate = false)
        }
        updateFooter(force = true)
        pollActiveLine()
        requestLayout()
        invalidate()
        onVisibilityChanged()
    }

    private fun updateFooter(force: Boolean) {
        val song = nowPlaying.song
        val title = song?.title.orEmpty()
        val length = song?.length ?: 0L
        val sec = nowPlaying.position.coerceIn(0L, max(length, 0L)) / SECOND_MS
        if (force || title != lastTitle) {
            lastTitle = title
            marqueeStart = SystemClock.uptimeMillis()
            updateTitleWidth()
        }
        if (force || sec != lastSecond || length != lastLength) {
            lastSecond = sec
            lastLength = length
            elapsedText = if (length > 0L) DateUtils.formatElapsedTime(sec) else ""
            durationText = if (length > 0L) DateUtils.formatElapsedTime(length / SECOND_MS) else ""
        }
        invalidate()
    }

    private fun updateTitleWidth() {
        titleWidth = if (lastTitle.isEmpty()) 0f else titlePaint.measureText(lastTitle)
    }

    private fun pollActiveLine() {
        removeCallbacks(pollRunnable)
        if ((!watching && !isShown) || !isMusicMode) return
        updateFooter(force = false)
        if (isSynced && syncedLines.isNotEmpty() && !manualBrowse && gesture != Gesture.SCROLL && gesture != Gesture.SCRUB) {
            val idx = (source?.indexAt(nowPlaying.position) ?: -1).coerceAtLeast(0)
            if (idx != activeIndex) focusOn(idx, animate = true)
        }
        if (nowPlaying.isPlaying) postDelayed(pollRunnable, POLL_MS)
    }

    private fun focusOn(index: Int, animate: Boolean) {
        if (layouts.isEmpty()) {
            activeIndex = -1
            return
        }
        val clamped = index.coerceIn(0, layouts.lastIndex)
        activeIndex = clamped
        val target = lineCenters[clamped]
        scrollTarget = target
        if (animate) {
            val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
            scrollYSpring.animateTo(target, spec)
            focusSpring.animateTo(clamped.toFloat(), spec)
        } else {
            scrollYSpring.snapTo(target)
            focusSpring.snapTo(clamped.toFloat())
        }
    }

    private fun alignment() = when (if (isDock) 1 else column) {
        1 -> Layout.Alignment.ALIGN_CENTER
        2 -> Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_NORMAL
    }

    private fun rebuildLayouts() {
        val th = theme ?: return
        val w = (layoutWidth - padX * 2f).toInt()
        if (w <= 0 || displayTexts.isEmpty()) {
            layouts = emptyArray()
            lineTops = FloatArray(0)
            lineCenters = FloatArray(0)
            lineHeights = FloatArray(0)
            return
        }
        val align = alignment()
        val gap = th.dp(Globals.Space.LYRIC_LINE_GAP) * th.tokens.lyricsSize
        val n = displayTexts.size
        val built = Array(n) { i ->
            StaticLayout.Builder.obtain(displayTexts[i], 0, displayTexts[i].length, paint, w)
                .setAlignment(align)
                .setIncludePad(false)
                .setLineSpacing(0f, LINE_SPACING_MULT)
                .setMaxLines(MAX_WRAP_LINES)
                .build()
        }
        val tops = FloatArray(n)
        val centers = FloatArray(n)
        val heights = FloatArray(n)
        var y = 0f
        for (i in 0 until n) {
            val h = built[i].height.toFloat()
            tops[i] = y
            heights[i] = h
            centers[i] = y + h / 2f
            y += h + gap
        }
        layouts = built
        lineTops = tops
        lineCenters = centers
        lineHeights = heights
        if (activeIndex in 0 until n) {
            scrollYSpring.snapTo(centers[activeIndex])
            focusSpring.snapTo(activeIndex.toFloat())
        }
    }

    // ------------------------------------------------------------------ measuring

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val ws = theme?.tokens?.lyricsWidth ?: 1f
        val maxW = (Globals.Space.NOW_MAX_WIDTH * d * ws).roundToInt()
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            maxW
        } else if (isDock) {
            MeasureSpec.getSize(widthMeasureSpec)
        } else {
            minOf(MeasureSpec.getSize(widthMeasureSpec), maxW)
        }
        val h = if (totalHeight > 0f) ceil(totalHeight).toInt() else (FALLBACK_HEIGHT_DP * d).roundToInt()
        setMeasuredDimension(w.coerceAtLeast(1), resolveSize(h.coerceAtLeast(1), heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w > 0 && w != layoutWidth) {
            layoutWidth = w
            rebuildLayouts()
        }
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        val th = theme ?: return
        val scrubP = scrubPresence.value.coerceIn(0f, 1f)
        val hintP = hintPresence.value.coerceIn(0f, 1f)
        val pauseFade = 1f - PAUSED_DIM * pausedDim.value.coerceIn(0f, 1f)

        drawLyrics(canvas, pauseFade * (1f - SCRUB_LYRICS_DIM * scrubP))
        if (hintP > 0.005f) drawHint(canvas, hintP)
        if (scrubP > 0.005f) drawScrub(canvas, th, scrubP)
        drawFooter(canvas, (1f - scrubP) * footerPresence.value.coerceIn(0f, 1f))
    }

    private fun drawLyrics(canvas: Canvas, masterAlpha: Float) {
        val n = layouts.size
        if (n == 0) return
        val innerTop = 0f
        val innerBot = lyricsEnd
        val innerH = (innerBot - innerTop).coerceAtLeast(1f)
        val midY = innerTop + innerH * LYRICS_CENTER_SHARE
        val scroll = scrollYSpring.value
        val focus = focusSpring.value
        val innerW = (width - padX * 2f).coerceAtLeast(1f)
        val pivotX = when (if (isDock) 1 else column) {
            1 -> innerW / 2f
            2 -> innerW
            else -> 0f
        }
        drawnCount = 0
        val centre = nearestIndex(scroll).coerceIn(0, n - 1)
        val from = (centre - NEIGHBOUR_RADIUS).coerceAtLeast(0)
        val to = (centre + NEIGHBOUR_RADIUS).coerceAtMost(n - 1)

        val clip = canvas.save()
        canvas.clipRect(padX, innerTop, width - padX, innerBot)
        val layer = canvas.saveLayer(padX, innerTop, width - padX, innerBot, null)
        for (i in from..to) {
            val dist = if (manualBrowse || gesture == Gesture.SCROLL) {
                abs(lineCenters[i] - scroll) / (paint.fontSpacing * 1.15f).coerceAtLeast(1f)
            } else {
                abs(i - focus)
            }
            val top = midY + lineTops[i] - scroll
            val bottom = top + lineHeights[i]
            if (bottom < innerTop || top > innerBot) continue
            val alpha = alphaForDistance(dist) * masterAlpha * if (isPlaceholder) Globals.Alpha.OUTLINE else 1f
            if (alpha <= 0.005f) continue

            if (drawnCount < MAX_DRAWN) {
                drawnIndex[drawnCount] = i
                drawnTop[drawnCount] = top
                drawnBottom[drawnCount] = bottom
                drawnCount++
            }
            val emphasis = (1f - dist).coerceIn(0f, 1f)
            val scale = 1f + (Globals.Motion.LYRIC_ACTIVE_SCALE - 1f) * emphasis
            paint.color = Theme.withAlpha(fgColor, alpha)
            val save = canvas.save()
            canvas.translate(padX, top)
            if (scale > 1.0005f) canvas.scale(scale, scale, pivotX, lineHeights[i] / 2f)
            layouts[i].draw(canvas)
            canvas.restoreToCount(save)
        }
        // A short feather at both edges lets lines reach the ends instead of vanishing early.
        val feather = minOf(FEATHER_DP * d, innerH / 2f)
        if (feather > 0.5f) {
            featherPaint.shader = featherOf(feather)
            val top = canvas.save()
            canvas.translate(0f, innerTop)
            canvas.drawRect(padX, 0f, width - padX, feather, featherPaint)
            canvas.restoreToCount(top)
            canvas.translate(0f, innerBot)
            canvas.scale(1f, -1f)
            canvas.drawRect(padX, 0f, width - padX, feather, featherPaint)
        }
        canvas.restoreToCount(layer)
        canvas.restoreToCount(clip)
    }

    /** The song's name in the middle, its two times at the sides; a long name scrolls, faded at both ends. */
    private fun drawFooter(canvas: Canvas, alpha: Float) {
        if (alpha <= 0.005f) return
        val colour = Theme.withAlpha(mutedColor, alpha * FOOTER_ALPHA)
        timePaint.color = colour
        titlePaint.color = colour
        val left = padX
        val right = width - padX
        val elapsedW = if (elapsedText.isEmpty()) 0f else timePaint.measureText(elapsedText)
        val durationW = if (durationText.isEmpty()) 0f else timePaint.measureText(durationText)
        if (elapsedText.isNotEmpty()) canvas.drawText(elapsedText, left, footerBaseline, timePaint)
        if (durationText.isNotEmpty()) canvas.drawText(durationText, right - durationW, footerBaseline, timePaint)
        if (lastTitle.isEmpty() || isNameOnly) return

        val gap = FOOTER_SIDE_GAP_DP * d
        val slotLeft = left + elapsedW + if (elapsedW > 0f) gap else 0f
        val slotRight = right - durationW - if (durationW > 0f) gap else 0f
        val slotW = (slotRight - slotLeft).coerceAtLeast(0f)
        if (slotW <= 1f) return

        val save = canvas.save()
        canvas.clipRect(slotLeft, footerBaseline + titlePaint.ascent() - 2f, slotRight, footerBaseline + titlePaint.descent() + 2f)
        if (titleWidth <= slotW) {
            canvas.drawText(lastTitle, slotLeft + (slotW - titleWidth) / 2f, footerBaseline, titlePaint)
        } else {
            val overflow = titleWidth - slotW
            val travelMs = (overflow / (MARQUEE_DP_PER_S * d) * SECOND_MS).toLong().coerceAtLeast(MIN_TRAVEL_MS)
            val cycle = MARQUEE_HOLD_MS * 2 + travelMs
            val t = (SystemClock.uptimeMillis() - marqueeStart) % cycle
            val offset = when {
                t < MARQUEE_HOLD_MS -> 0f
                t < MARQUEE_HOLD_MS + travelMs -> overflow * ((t - MARQUEE_HOLD_MS) / travelMs.toFloat())
                else -> overflow
            }
            titlePaint.shader = fadeEnds(slotLeft, slotRight, colour)
            canvas.drawText(lastTitle, slotLeft - offset, footerBaseline, titlePaint)
            titlePaint.shader = null
            if (watching && isMusicMode) postInvalidateDelayed(MARQUEE_FRAME_MS)
        }
        canvas.restoreToCount(save)
    }

    /** Clear at an edge of the lyrics, solid [feather] px in; both edges wear it, and it is kept until that changes. */
    private fun featherOf(feather: Float): LinearGradient {
        featherShader?.takeIf { feather == featherHeight }?.let { return it }
        return LinearGradient(0f, 0f, 0f, feather, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP).also {
            featherShader = it
            featherHeight = feather
        }
    }

    /** The name's colour, fading to nothing at both ends of its slot; kept until the slot or colour changes. */
    private fun fadeEnds(left: Float, right: Float, colour: Int): LinearGradient {
        val kept = titleShader
        if (kept != null && left == shaderLeft && right == shaderRight && colour == shaderColor) return kept
        val feather = minOf(TITLE_FEATHER_DP * d, (right - left) * 0.25f) / (right - left)
        val clear = colour and 0x00FFFFFF
        val made = LinearGradient(
            left, 0f, right, 0f, intArrayOf(clear, colour, colour, clear),
            floatArrayOf(0f, feather, 1f - feather, 1f), Shader.TileMode.CLAMP,
        )
        titleShader = made
        shaderLeft = left
        shaderRight = right
        shaderColor = colour
        return made
    }

    private fun drawHint(canvas: Canvas, p: Float) {
        val cx = when {
            holdSide < 0 -> padX + HINT_INSET_DP * d
            holdSide > 0 -> width - padX - HINT_INSET_DP * d
            else -> width / 2f
        }
        val cy = lyricsEnd / 2f
        val spread = hintSpread.value
        val out = HINT_SPREAD_DP * d * spread
        val shown = p * spread.coerceIn(0f, 1f)
        if (hasExtra) drawDisc(canvas, extraIcon, cx, cy - out, shown, extraArmed.value, if (liked && holdSide == 0) Globals.LIKED else null)
        drawDisc(canvas, hintIcon, cx, cy, p, hintArmed.value)
    }

    /** One hint, [p] here: a faint disc with [icon] on it, which fills in as it is [armed]; the icon keeps [own] colour if it has one. */
    private fun drawDisc(canvas: Canvas, icon: IconDrawable, cx: Float, cy: Float, p: Float, armed: Float, own: Int? = null) {
        if (p <= 0.005f) return
        val ready = armed.coerceIn(0f, 1f)
        val pop = 1f + (hintPop.value - 1f) * ready
        val half = d * HINT_ICON_DP * pop * (HINT_SHRINK + (1f - HINT_SHRINK) * p)
        hintPaint.color = Theme.withAlpha(fgColor, p * (HINT_ALPHA + (1f - HINT_ALPHA) * ready))
        canvas.drawCircle(cx, cy, half + HINT_PAD_DP * d, hintPaint)
        icon.style(Theme.withAlpha(own ?: Theme.mix(fgColor, hintInk, ready), p))
        icon.setBounds((cx - half).roundToInt(), (cy - half).roundToInt(), (cx + half).roundToInt(), (cy + half).roundToInt())
        icon.draw(canvas)
    }

    private fun drawScrub(canvas: Canvas, th: Theme, p: Float) {
        val length = nowPlaying.song?.length ?: 0L
        val targetMs = (scrubBaseMs + scrubDeltaMs).coerceIn(0L, max(length, 0L))
        val share = if (length > 0L) (targetMs / length.toFloat()).coerceIn(0f, 1f) else 0f
        val barH = th.dp(Globals.Space.NOW_BAR)
        val barY = footerBaseline - timePaint.textSize * 0.35f
        val barW = (width - padX * 2f).coerceAtLeast(1f)
        trackRect.set(padX, barY - barH / 2f, width - padX, barY + barH / 2f)
        trackPaint.alpha = (p * TRACK_ALPHA * OPAQUE).roundToInt()
        canvas.drawRoundRect(trackRect, barH / 2f, barH / 2f, trackPaint)
        fillRect.set(padX, barY - barH / 2f, padX + (barW * share).coerceAtLeast(barH), barY + barH / 2f)
        fillPaint.alpha = (p * OPAQUE).roundToInt()
        canvas.drawRoundRect(fillRect, barH / 2f, barH / 2f, fillPaint)

        val labelY = trackRect.top - SCRUB_LABEL_GAP_DP * d
        deltaPaint.color = Theme.withAlpha(if (scrubCancelled) mutedColor else fgColor, p)
        timePaint.color = Theme.withAlpha(mutedColor, p)
        canvas.drawText(deltaText, padX + (barW - deltaPaint.measureText(deltaText)) / 2f, labelY, deltaPaint)
        if (length > 0L) canvas.drawText(targetTimeText, width - padX - timePaint.measureText(targetTimeText), labelY, timePaint)
    }

    private fun alphaForDistance(dist: Float): Float = when {
        dist <= 1f -> 1f - (1f - Globals.Alpha.LYRIC_NEAR) * dist
        dist <= 2f -> Globals.Alpha.LYRIC_NEAR - (Globals.Alpha.LYRIC_NEAR - Globals.Alpha.LYRIC_FAR) * (dist - 1f)
        else -> Globals.Alpha.LYRIC_FAR
    }

    private fun nearestIndex(scrollY: Float): Int {
        var best = 0
        var bestDist = Float.MAX_VALUE
        for (i in lineCenters.indices) {
            val dist = abs(lineCenters[i] - scrollY)
            if (dist < bestDist) {
                bestDist = dist
                best = i
            }
        }
        return best
    }

    private fun lineAtY(y: Float): Int {
        for (k in 0 until drawnCount) if (y in drawnTop[k]..drawnBottom[k]) return drawnIndex[k]
        return -1
    }

    // ------------------------------------------------------------------ touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (isPlaceholder || !isMusicMode) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // The strip under a dock is the system's (home, back, its own hold): neither the player nor home answers there.
                if (isDock && e.y > height - dockStrip) return true
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
                downX = e.x
                downY = e.y
                lastY = e.y
                gesture = Gesture.PENDING
                choice = HoldChoice.None
                heldX = 0f
                heldY = 0f
                stopHold()
                holdSide = when {
                    e.x < width * HOLD_EDGE_SHARE -> -1
                    e.x > width * (1f - HOLD_EDGE_SHARE) -> 1
                    else -> 0
                }
                postDelayed(holdHintRunnable, HOLD_HINT_MS)
                // Lyrics that can scroll keep their drags; at their ends home takes the drag (search, widgets).
                if (canBrowse) parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                val dx = e.x - downX
                val dy = e.y - downY
                heldX = dx
                heldY = dy
                when (gesture) {
                    Gesture.PENDING -> {
                        if (abs(dx) > slop * SCRUB_SLOP_MULT && abs(dx) > abs(dy) * SCRUB_AXIS_BIAS) {
                            stopHold()
                            parent.requestDisallowInterceptTouchEvent(true)
                            startScrub()
                            updateScrub(dx)
                        } else if (abs(dy) > slop && abs(dy) > abs(dx)) {
                            stopHold()
                            if (canBrowse && canScrollLyrics(dy)) {
                                parent.requestDisallowInterceptTouchEvent(true)
                                removeCallbacks(resumeFollow)
                                manualBrowse = true
                                gesture = Gesture.SCROLL
                                scrollTarget = scrollYSpring.value
                                scrollByFinger(e.y - lastY)
                            } else {
                                parent.requestDisallowInterceptTouchEvent(false)
                                gesture = Gesture.NONE
                                return false
                            }
                        }
                    }
                    // Until the hint is ready there is nothing to choose; when it is, where the finger has got to counts.
                    Gesture.HOLD -> if (e.eventTime - e.downTime >= HOLD_ARM_MS) choose()
                    Gesture.SCROLL -> scrollByFinger(e.y - lastY)
                    Gesture.SCRUB -> updateScrub(dx)
                    Gesture.NONE -> Unit
                }
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                velocity?.addMovement(e)
                when (gesture) {
                    Gesture.PENDING -> {
                        stopHold()
                        handleTap(e.y)
                    }
                    Gesture.HOLD -> endHold()
                    Gesture.SCROLL -> endScroll()
                    Gesture.SCRUB -> endScrub()
                    Gesture.NONE -> Unit
                }
                gesture = Gesture.NONE
                velocity?.recycle()
                velocity = null
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelHold()
                if (gesture == Gesture.SCROLL) {
                    removeCallbacks(resumeFollow)
                    postDelayed(resumeFollow, RESUME_FOLLOW_MS)
                }
                if (gesture == Gesture.SCRUB) scrubPresence.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                gesture = Gesture.NONE
                velocity?.recycle()
                velocity = null
            }
        }
        return true
    }

    private fun stopHold() {
        removeCallbacks(holdHintRunnable)
        removeCallbacks(holdArmRunnable)
    }

    private fun handleTap(y: Float) {
        if (pendingTapAction != TAP_NONE) {
            removeCallbacks(singleTapCommit)
            pendingTapAction = TAP_NONE
            pendingSeekIndex = -1
            feel(Haptic.Open)
            onOpenViewer()
            return
        }
        val idx = if (isSynced && y in 0f..lyricsEnd) lineAtY(y) else -1
        if (idx >= 0 && idx != activeIndex) {
            pendingTapAction = TAP_SEEK
            pendingSeekIndex = idx
        } else {
            // Single tap reveals the indicators for 3 s; hold middle plays/pauses.
            pendingTapAction = TAP_SHOW_FOOTER
            pendingSeekIndex = -1
        }
        postDelayed(singleTapCommit, doubleTapTimeout)
    }

    /** Whether there are lines to scroll through. */
    private val canBrowse get() = layouts.size > 1 && !isNameOnly

    private fun canScrollLyrics(dy: Float): Boolean {
        if (lineCenters.isEmpty()) return false
        val current = scrollYSpring.value
        return if (dy > 0f) current > lineCenters.first() + SCROLL_EDGE_PX else current < lineCenters.last() - SCROLL_EDGE_PX
    }

    private fun scrollByFinger(dy: Float) {
        if (lineCenters.isEmpty()) return
        val minY = lineCenters.first()
        val maxY = lineCenters.last()
        val next = scrollTarget - dy
        scrollTarget = when {
            next < minY -> minY - rubberBand(minY - next, RUBBER_SPAN, RUBBER_COEF)
            next > maxY -> maxY + rubberBand(next - maxY, RUBBER_SPAN, RUBBER_COEF)
            else -> next
        }
        scrollYSpring.snapTo(scrollTarget)
    }

    private fun endScroll() {
        if (lineCenters.isEmpty()) return
        velocity?.computeCurrentVelocity(SECOND_MS.toInt())
        val vy = -(velocity?.yVelocity ?: 0f)
        val coasted = (scrollTarget + vy * COAST_FACTOR).coerceIn(lineCenters.first(), lineCenters.last())
        scrollTarget = coasted
        scrollYSpring.animateTo(coasted, settings.spring(SettingsRegistry.MOVE_MOTION), vy)
        postDelayed(resumeFollow, RESUME_FOLLOW_MS)
    }

    private fun startScrub() {
        gesture = Gesture.SCRUB
        scrubBaseMs = nowPlaying.position
        scrubDeltaMs = 0L
        scrubCancelled = true
        lastDeltaSec = 0L
        updateScrubStrings()
        scrubPresence.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private fun updateScrub(dx: Float) {
        val norm = dx / width.toFloat().coerceAtLeast(1f)
        val deltaSec = norm.sign * (abs(norm) * SCRUB_LINEAR_SEC + norm * norm * SCRUB_ACCEL_SEC)
        val length = nowPlaying.song?.length ?: 0L
        val target = (scrubBaseMs + (deltaSec * SECOND_MS).toLong()).coerceIn(0L, max(length, 0L))
        val delta = target - scrubBaseMs
        val cancelled = abs(delta) < CANCEL_DEADZONE_MS
        if (cancelled != scrubCancelled) {
            scrubCancelled = cancelled
            if (cancelled) feel(Haptic.Disarm)
        }
        val sec = delta / SECOND_MS
        if (sec != lastDeltaSec) {
            lastDeltaSec = sec
            if (!cancelled) feel(Haptic.Step)
        }
        scrubDeltaMs = delta
        updateScrubStrings()
        invalidate()
    }

    private fun updateScrubStrings() {
        val sec = abs(scrubDeltaMs) / SECOND_MS
        deltaText = when {
            scrubCancelled -> "+00:00"
            scrubDeltaMs > 0L -> "+${DateUtils.formatElapsedTime(sec)}"
            else -> "-${DateUtils.formatElapsedTime(sec)}"
        }
        val length = nowPlaying.song?.length ?: 0L
        targetTimeText = DateUtils.formatElapsedTime((scrubBaseMs + scrubDeltaMs).coerceIn(0L, max(length, 0L)) / SECOND_MS)
    }

    private fun endScrub() {
        scrubPresence.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        val length = nowPlaying.song?.length ?: 0L
        if (!scrubCancelled && length > 0L) {
            feel(Haptic.Land)
            nowPlaying.seekTo((scrubBaseMs + scrubDeltaMs).coerceIn(0L, length))
            manualBrowse = false
        }
    }

    /** Let go of a hold: once it is armed it does it, and the hint stays a moment to say so. */
    private fun endHold() {
        val chosen = choice
        if (chosen == HoldChoice.None) return cancelHold()
        stopHold()
        choice = HoldChoice.None
        popHint()
        when (chosen) {
            HoldChoice.Extra -> if (holdSide == 0) {
                feel(if (liked) Haptic.Off else Haptic.On)
                // The heart says at once how it is now, while the hint lingers.
                liked = !liked
                heartIcon.filled = liked
                nowPlaying.toggleLike()
            } else {
                nowPlaying.upNext(::showQueue)
            }
            else -> {
                feel(Haptic.Do)
                act(holdSide)
            }
        }
        postDelayed(hideHint, HINT_FLASH_MS)
    }

    /** What is next, as a menu out of the player: a line goes to that song. */
    private fun showQueue(songs: List<UpNext>) {
        if (!isShown) return
        if (songs.isEmpty()) return feel(Haptic.No)
        onMenu(songs.map { song -> MenuOption(Icons.music, if (song.artist.isEmpty()) song.title else "${song.title} · ${song.artist}") { song.play() } }, this)
    }

    private fun cancelHold() {
        stopHold()
        pick(HoldChoice.None)
        hideHint.run()
    }

    private companion object {
        const val STYLE_BLUR = 0
        const val STYLE_SURFACE = 1
        const val STYLE_ACCENT = 2

        const val SCROLL_PRECISION = 0.5f
        const val FOCUS_PRECISION = 0.002f
        const val PRESENCE_PRECISION = 0.004f
        const val POLL_MS = 120L
        const val SECOND_MS = 1000L

        /** Lines of lyrics showing (the middle one current): compact by default, expanding smoothly via the top handle. */
        const val DOCK_LINES = 2.6f
        const val FLOAT_LINES = 3.4f
        const val LYRICS_CENTER_SHARE = 0.5f
        const val FEATHER_DP = 8f
        const val NEIGHBOUR_RADIUS = 6
        const val MAX_DRAWN = 16
        const val MAX_WRAP_LINES = 2
        const val LINE_SPACING_MULT = 1.04f
        const val FALLBACK_HEIGHT_DP = 88f

        const val DOCK_PAD_X_DP = 20f
        const val DOCK_GAP_DP = 2f
        const val FOOTER_GAP_DP = 8f
        const val FOOTER_SHOW_MS = 3000L
        const val FOOTER_SIDE_GAP_DP = 10f
        const val FOOTER_MIN_SCALE = 0.85f
        const val FOOTER_ALPHA = 0.85f
        const val TITLE_FEATHER_DP = 14f
        const val MARQUEE_HOLD_MS = 1800L
        const val MIN_TRAVEL_MS = 1000L
        const val MARQUEE_DP_PER_S = 26f
        const val MARQUEE_FRAME_MS = 32L

        const val ACTIVE_WEIGHT_BOOST = 140f
        const val WEIGHT_MIN = 300
        const val WEIGHT_MAX = 900
        const val OPAQUE = 255

        const val BLUR_TINT_ALPHA = 0.34f
        const val MUTED_ON_FILL = 0.7f
        const val PAUSED_DIM = 0.32f
        const val SCRUB_LYRICS_DIM = 0.65f
        const val TRACK_ALPHA = 0.25f

        // The hint a hold (or a tap on play/pause) shows: the same one for every action.
        const val HINT_ALPHA = 0.16f
        const val HINT_ICON_DP = 14f
        const val HINT_PAD_DP = 12f
        const val HINT_INSET_DP = 30f
        const val HINT_SHRINK = 0.82f
        const val HINT_POP_START = 1.28f
        const val HINT_FLASH_MS = 280L
        const val HOLD_EDGE_SHARE = 0.3f
        const val HOLD_HINT_MS = 180L
        const val HOLD_ARM_MS = 400L

        /** How far (dp) above the first hint the extra one stands. */
        const val HINT_SPREAD_DP = 60f

        const val SCRUB_SLOP_MULT = 1.4f
        const val SCRUB_AXIS_BIAS = 1.35f
        const val SCRUB_LINEAR_SEC = 28f
        const val SCRUB_ACCEL_SEC = 26f
        const val SCRUB_LABEL_GAP_DP = 4f
        const val CANCEL_DEADZONE_MS = 1200L

        const val SCROLL_EDGE_PX = 4f
        const val RUBBER_SPAN = 140f
        const val RUBBER_COEF = 0.55f
        const val COAST_FACTOR = 0.22f
        const val RESUME_FOLLOW_MS = 4000L

        const val TAP_NONE = 0
        const val TAP_SHOW_FOOTER = 1
        const val TAP_SEEK = 2

        val NOTHING_PLAYING = listOf("Nothing playing")
        val PLACEHOLDER_LINES = listOf("Lyrics", "Synced lines appear here")
    }
}
