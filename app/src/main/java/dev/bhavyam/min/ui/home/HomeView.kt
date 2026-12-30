package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import dev.bhavyam.min.Globals
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.groups.GroupLook
import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.groups.Slot
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.music.LyricsSource
import dev.bhavyam.min.music.NowPlaying
import dev.bhavyam.min.music.PlayerBackend
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.signals.Signal
import dev.bhavyam.min.signals.Signals
import dev.bhavyam.min.theme.Anchor
import dev.bhavyam.min.theme.Grid
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.Tokens
import dev.bhavyam.min.theme.Wallpaper
import dev.bhavyam.min.ui.common.Defocus
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.popup.MenuOption
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Home: the clock, each group — and in Music Mode, the live lyrics and tactile now-playing blocks —
 * each a block at its own anchor, on the wallpaper or background colour. Music Mode keeps its own
 * separate saved anchors ([musicAnchors]) so toggling it morphs blocks smoothly without disturbing
 * the regular home layout.
 *
 * A downward drag anywhere is handed to [Host] to pull the search layer down, an upward one to slide
 * home up to the widgets page ([shift]); holding still on the empty background opens the editor.
 */
@SuppressLint("ViewConstructor")
class HomeView(
    context: Context,
    private val settings: SettingsStore,
    wallpaper: Wallpaper,
    prefs: SharedPreferences,
    private val nowPlaying: NowPlaying,
    private val playerProvider: () -> PlayerBackend?,
    private val lyricsProvider: () -> LyricsSource?,
    private val signals: Signals,
    private val host: Host,
) : ViewGroup(context), Themed {

    interface Host {
        fun tapped(item: SearchItem, source: View)
        fun held(item: SearchItem, source: View)
        fun openEditor()
        fun dragSearch(distance: Float)
        fun releaseSearch(velocity: Float)

        /** Whether there is a widgets page to slide up to, and whether home is slid up to it now. */
        val hasWidgets: Boolean
        val isWidgetsOpen: Boolean

        /** Whether that page shows no widget now. */
        val isPageEmpty: Boolean

        /** [distance] is how far up the finger has gone (px); [velocity] is negative going up. */
        fun dragWidgets(distance: Float)
        fun releaseWidgets(velocity: Float)
        fun closeWidgets()

        /** Empty home was held while slid up to the widgets page, at ([x], [y]) on the screen. */
        fun heldPage(x: Float, y: Float)

        /** Music Mode interactions. */
        fun openLyrics()
        fun showMusicMenu(options: List<MenuOption>, anchor: View)
        fun openPlayer(source: View)
        fun shareTrack(text: String, source: View)
        fun requestNotificationAccess()
        fun toggleMusicMode()

        /** What the corner shows was touched, at [source]. */
        fun tappedSignal(signal: Signal, source: View)
    }

    private var widgetBlurShare = 0f
    private var pauseBlurShare = 0f

    private val wall = WallpaperView(
        context, settings, wallpaper,
        onPauseSoftness = { soft ->
            pauseBlurShare = soft
            updateWallBlur()
        },
        onFlow = ::invalidate, // a blurred dock shows a copy of it
    )

    private val clock = ClockView(context).apply {
        setOnLongClickListener { host.openEditor(); true }
    }

    private val nowPlayingView = NowPlayingView(
        context = context,
        settings = settings,
        nowPlaying = nowPlaying,
        playerProvider = playerProvider,
        onMenu = host::showMusicMenu,
        onOpenPlayer = host::openPlayer,
        onShare = host::shareTrack,
        onAllow = host::requestNotificationAccess,
        onPlayingVisual = { playing ->
            wall.setMusicPaused(isMusicMode && !playing)
        },
    ).apply { visibility = GONE }

    private val lyricsView = LyricsView(
        context = context,
        settings = settings,
        nowPlaying = nowPlaying,
        lyricsProvider = lyricsProvider,
        onOpenViewer = host::openLyrics,
        onMenu = host::showMusicMenu,
        onVisibilityChanged = {
            rebuildBlocks()
            requestLayout()
        },
    ).apply { visibility = GONE }

    /** The one surface of the bottom dock, drawn flush to the screen edges and carried along when home slides up. */
    private val dockBackdrop = DockBackdrop(resources.displayMetrics.density)

    /** The block the editor holds up: a docked player floats while it is carried, so it can be put anywhere. */
    private var liftedBlock: Block? = null

    /** Where the blocks' box ended at the last layout, to glide them when the dock arrives or leaves. */
    private var lastBoxBottom = 0f

    /** What is going on, in a top corner; with something playing, that is Music Mode's button. */
    private val corner: CornerView = CornerView(context, settings, signals, onTap = host::tappedSignal, onHold = ::listSignals)

    /** Draws the card that is carried, as a row of home (never shown itself). */
    private val icons = MinApp.of(context).appIcons
    private val painter = GroupView(context, settings, icons, onTap = { _, _ -> }, onHold = { _, _ -> })

    /** Separate portrait/landscape anchors for Music Mode blocks. */
    val musicAnchors = MusicAnchors(prefs)

    /** Real system navigation-bar inset (px), without [Globals.Space.HOME_BOTTOM] so the dock hugs the bottom bezel. */
    private var navBottom = 0

    /** The strip along the bottom edge whose holds and swipes are the system's: at least as tall as its bar. */
    private var gestureBottom = 0

    /** True while Music Mode home is active. */
    var isMusicMode = settings[SettingsRegistry.MUSIC_MODE]
        private set

    private var studioEditing = false

    /** 0 regular home … 1 Music Mode blocks fully present. */
    private val musicPresence = Spring(DIM_PRECISION) { p ->
        val c = p.coerceIn(0f, 1f)
        val s = MUSIC_SCALE_FROM + (1f - MUSIC_SCALE_FROM) * c
        nowPlayingView.alpha = 0f
        nowPlayingView.visibility = GONE
        lyricsView.alpha = c
        lyricsView.scaleX = s * lyricsMotion.fit
        lyricsView.scaleY = s * lyricsMotion.fit
        if (c <= 0f && !isMusicMode) {
            lyricsView.visibility = GONE
        }
    }

    /** Called on every frame a block moves or the layout changes (the editor redraws its outlines). */
    var onBlocksMoved: (() -> Unit)? = null

    private val clockMotion = BlockMotion(clock, settings) { onBlocksMoved?.invoke() }
    private val nowPlayingMotion = BlockMotion(nowPlayingView, settings) { onBlocksMoved?.invoke() }
    private val lyricsMotion = BlockMotion(lyricsView, settings) { onBlocksMoved?.invoke() }

    /** The groups' views, in home's order. */
    private val groupViews = ArrayList<GroupView>()
    private val groupMotions = ArrayList<BlockMotion>()
    private var groups: List<HomeGroup> = emptyList()
    private var find: (String) -> SearchItem? = { null }

    /** Every block on home now: the clock first, then Music Mode blocks (when active), then each group. */
    val blocks = ArrayList<Block>().apply { add(Block.Clock) }

    private var theme: Theme? = null
    private var tokens: Tokens? = null

    /** Where each block was last laid out (null: never), so a new anchor glides there cleanly across mode flips. */
    private var clockPlaced: Anchor? = null
    private var nowPlayingPlaced: Anchor? = null
    private var lyricsPlaced: Anchor? = null
    private val groupPlaced = ArrayList<Anchor?>()

    private val box = Placement.Box()
    private var reqs = emptyArray<Placement.Req>()
    private var outs = emptyArray<Placement.Out>()
    private var probe = emptyArray<Placement.Out>()

    /** The blocks in the order they take their spots: their indices, requests, and results. */
    private var turns = IntArray(0)
    private var turnReqs = emptyArray<Placement.Req>()
    private var turnOuts = emptyArray<Placement.Out>()

    /** Which block keeps its spot when two want the same room. */
    val blockOrder = BlockOrder(prefs)

    /** Where the editor would put the lifted block if it were let go now (null: back where it was): the others make room for it. */
    private var trial: Anchor? = null

    /** The blocks took new places without any of their own spots changing: they glide there. */
    private var rearranged = false

    /** Landscape-ish: the screen is wider than tall, and blocks use their wide anchors. */
    val isWide get() = width > height

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var pull = Pull.NONE
    private var velocity: VelocityTracker? = null

    /** What a vertical drag on home is moving. */
    private enum class Pull { NONE, SEARCH, WIDGETS }

    /** While the widgets page is up or album art is paused, the wallpaper softens smoothly. */
    private val focus = Defocus(wall, Globals.Motion.RECEDE_BLUR * resources.displayMetrics.density)
    private var veil = 0

    /** Fades what passes the top edge out, from nothing at the very top. */
    private val melt = Paint().apply { blendMode = BlendMode.DST_IN }

    private val onPlayerChanged: () -> Unit = ::syncMusicToggle

    init {
        // Rows open gaps for a carried card, and unnamed groups' name hints float above them: both draw past the groups' box.
        clipChildren = false
        // The wallpaper fills the whole screen, under the bars too, not just the padded box.
        clipToPadding = false
        addView(wall)
        addView(clock)
        addView(lyricsView)
        addView(corner)
        musicPresence.snapTo(if (isMusicMode) 1f else 0f)
        lyricsView.isMusicMode = isMusicMode
        if (isMusicMode) {
            nowPlayingView.visibility = GONE
            lyricsView.syncLyrics()
        } else {
            lyricsView.visibility = GONE
        }
        rebuildBlocks()
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val edge = (Globals.Space.EDGE * resources.displayMetrics.density).toInt()
            val bottom = (Globals.Space.HOME_BOTTOM * resources.displayMetrics.density).toInt()
            navBottom = bars.bottom
            gestureBottom = maxOf(bars.bottom, insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
            setPadding(bars.left + edge, bars.top + edge, bars.right + edge, bars.bottom + bottom)
            melt.shader = LinearGradient(0f, 0f, 0f, paddingTop.toFloat(), Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
            insets
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        playerProvider()?.addListener(onPlayerChanged)
        nowPlaying.addListener(onPlayerChanged)
        syncMusicToggle()
        wall.setMusicPaused(isMusicMode && !nowPlaying.isPlaying)
    }

    override fun onDetachedFromWindow() {
        playerProvider()?.removeListener(onPlayerChanged)
        nowPlaying.removeListener(onPlayerChanged)
        super.onDetachedFromWindow()
    }

    /** Enters or exits Music Mode home with a smooth spring morph. */
    fun setMusicMode(on: Boolean) {
        if (isMusicMode == on) return
        isMusicMode = on
        lyricsView.isMusicMode = on
        if (on) {
            nowPlayingView.visibility = GONE
            lyricsView.syncLyrics()
            wall.setMusicPaused(!nowPlaying.isPlaying)
        } else {
            lyricsView.visibility = GONE
            wall.setMusicPaused(false)
        }
        nowPlayingPlaced = null
        lyricsPlaced = null
        rebuildBlocks()
        syncMusicToggle()
        musicPresence.animateTo(if (on) 1f else 0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
        requestLayout()
    }

    /** Called by [dev.bhavyam.min.ui.studio.StudioView] so home hides its corner and shows Lyrics placeholder if needed. */
    fun setStudioEditing(editing: Boolean) {
        if (studioEditing == editing) return
        studioEditing = editing
        lyricsView.studioPreview = editing && isMusicMode
        syncMusicToggle()
        rebuildBlocks()
        requestLayout()
    }

    /** The editor holds [block] up (null: puts it down). A docked player floats meanwhile, so it can go anywhere. */
    fun setLifted(block: Block?) {
        if (liftedBlock == block) return
        liftedBlock = block
        trial = null
        rearranged = true
        if (width <= 0 || height <= 0) return requestLayout()
        forceLayout()
        measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        layout(left, top, right, bottom)
    }

    /** The lifted block is held over [anchor] (null: where it was): the others step aside, or go back to their own spots. */
    fun makeRoom(anchor: Anchor?) {
        if (trial == anchor) return
        trial = anchor
        rearranged = true
        requestLayout()
    }

    /** Goes back to an earlier [state] of which block goes first (undo, redo). */
    fun restoreOrder(state: BlockOrder.State) {
        blockOrder.restore(state)
        rearranged = true
        requestLayout()
    }

    /** Moves [block] to [anchor] in Music Mode (without touching regular home anchors). */
    fun moveMusicBlock(block: Block, anchor: Anchor) {
        musicAnchors.move(block, isWide, anchor)
        requestLayout()
    }

    /** Restores a Music Mode anchor snapshot (Studio Undo/Redo). */
    fun restoreMusicAnchors(state: MusicAnchors.State) {
        musicAnchors.restore(state)
        requestLayout()
    }

    /** Resets Music Mode anchors back to defaults. */
    fun resetMusicAnchors() {
        musicAnchors.reset()
        requestLayout()
    }

    /** Music Mode's button is one of the things the corner shows, while something can play or the mode is on. */
    fun syncMusicToggle() {
        if (isMusicMode || nowPlaying.song != null || nowPlaying.hasPlayer) {
            val rank = if (isMusicMode || nowPlaying.isPlaying) Signal.Rank.Music else Signal.Rank.MusicReady
            signals.raise(Signal(MUSIC, rank, Icons.music, "Music mode", isOn = isMusicMode) { _, view ->
                view.feel(if (isMusicMode) Haptic.Off else Haptic.On)
                host.toggleMusicMode()
            })
        } else {
            signals.drop(MUSIC)
        }
        corner.away = studioEditing
    }

    /** Everything going on, to choose from: what only tells is there to be read. */
    private fun listSignals(from: View) = host.showMusicMenu(
        signals.now.filter(corner::isUsed).map { signal -> MenuOption(signal.glyph, signal.label) { host.tappedSignal(signal, from) } }, from,
    )

    private fun updateWallBlur() {
        val pauseWeight = Globals.Motion.PAUSE_BLUR / Globals.Motion.RECEDE_BLUR
        focus.set(maxOf(widgetBlurShare, pauseBlurShare * pauseWeight))
    }

    /** Shows [groups], each a block, their ids turned back into what search found ([resolve]). */
    fun setGroups(groups: List<HomeGroup>, resolve: (String) -> SearchItem?) {
        this.groups = groups
        this.find = resolve
        trying = -1
        tried = null
        // A view is kept while its group keeps its index, so it doesn't jump on a small change.
        while (groupViews.size < groups.size) {
            val v = GroupView(context, settings, icons, onTap = host::tapped, onHold = host::held)
            groupViews += v
            groupMotions += BlockMotion(v, settings) { onBlocksMoved?.invoke() }
            groupPlaced += null
            // Keep the corner above blocks in z-order.
            addView(v, indexOfChild(corner))
        }
        while (groupViews.size > groups.size) {
            removeView(groupViews.removeAt(groupViews.lastIndex))
            groupMotions.removeAt(groupMotions.lastIndex)
            groupPlaced.removeAt(groupPlaced.lastIndex)
        }
        rebuildBlocks()
        for (g in groups.indices) groupViews[g].setGroup(g, groups[g], find)
        theme?.let(::applyTheme)
    }

    private fun rebuildBlocks() {
        blocks.clear()
        blocks += Block.Clock
        if (isMusicMode) {
            blocks += Block.Lyrics
        }
        for (g in groups.indices) blocks += Block(g)
        sizeArrays()
    }

    private fun sizeArrays() {
        val n = blocks.size
        while (groupPlaced.size < groupViews.size) groupPlaced += null
        if (reqs.size == n) return
        reqs = Array(n) { Placement.Req() }
        turns = IntArray(n)
        turnReqs = Array(n) { reqs[it] }
        outs = Array(n) { Placement.Out() }
        probe = Array(n) { Placement.Out() }
        turnOuts = Array(n) { outs[it] }
    }

    /** Re-reads how live things are now: rows that say how they are. */
    fun refreshLive() {
        for (v in groupViews) v.refreshLive()
        syncMusicToggle()
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        tokens = theme.tokens
        wall.applyTheme(theme)
        clock.applyTheme(theme)
        nowPlayingView.applyTheme(theme)
        lyricsView.applyTheme(theme)
        corner.applyTheme(theme)
        painter.applyTheme(theme)
        for (g in groupViews.indices) themeOf(g)?.let(groupViews[g]::applyTheme)
        requestLayout()
    }

    /** A look being tried on a group by hand, before it is kept: which group, and the look. */
    private var trying = -1
    private var tried: GroupLook? = null

    /** What [group] wears: home's theme in its own look, if it has one. */
    fun themeOf(group: Int): Theme? {
        val t = theme ?: return null
        val look = if (group == trying) tried else groups.getOrNull(group)?.look
        return if (look == null) t else t.wearing(look.on(t.tokens))
    }

    /** Shows [group] in [look] without keeping it (every frame of a drag would be a write). */
    fun tryLook(group: Int, look: GroupLook) {
        trying = group
        tried = look
        themeOf(group)?.let { groupViews.getOrNull(group)?.applyTheme(it) }
        requestLayout()
    }

    /** Whether the phone's own wallpaper has to show through home (see [WallpaperView.showsThrough]). */
    val showsThrough get() = wall.showsThrough

    /**
     * Home arrives from the lock screen, [p] 0 … 1: the wallpaper's effect first ([washes] in, or
     * fades), then the blocks one after another, rising a little as they appear.
     */
    fun arrive(p: Float, washes: Boolean) {
        wall.arrive(p, washes)
        for (i in blocks.indices) motion(blocks[i]).arrive(blockArrival(i, p))
        invalidate()
    }

    private val lenses = HashMap<View, Defocus>()

    /**
     * A lens pulled on home: [p] 1 everything on it is a soft blur, 0 all sharp. The nearest thing, the
     * clock, comes into focus first and the groups after it; the wallpaper is left as it is.
     */
    fun focus(p: Float) {
        for (i in blocks.indices) {
            val v = view(blocks[i])
            val lag = i * FOCUS_LAG / blocks.size
            val soft = ((p * (1f + FOCUS_LAG)) - (FOCUS_LAG - lag)).coerceIn(0f, 1f)
            val blur = lenses.getOrPut(v) { Defocus(v, Globals.Motion.FOCUS_BLUR * resources.displayMetrics.density) }
            blur.set(soft)
            v.alpha = 1f - soft * soft
            val closer = (1f + soft * Globals.Motion.FOCUS_CLOSER) * motion(blocks[i]).fit
            v.scaleX = closer
            v.scaleY = closer
        }
    }

    /** How far block [i] has arrived. However many there are, their lags never take more than half the time. */
    private fun blockArrival(i: Int, arrived: Float): Float {
        val room = 1f - BLOCKS_FROM
        val lag = minOf(BLOCK_LAG, room / 2f / blocks.size)
        return ((arrived - BLOCKS_FROM - i * lag) / (room - blocks.size * lag)).coerceIn(0f, 1f)
    }

    /**
     * Home slid up [offset] px, [share] (0 … 1) of the way to where the widgets page first rests: the
     * blocks go up with it, while the wallpaper stays where it is and goes softly out of focus.
     */
    fun shift(offset: Float, share: Float) {
        scrollTo(0, offset.roundToInt())
        wall.translationY = scrollY.toFloat()
        widgetBlurShare = share
        updateWallBlur()
        veil = theme?.let { Theme.withAlpha(it.bg, share * Globals.Alpha.PAGE_SCRIM) } ?: 0
        invalidate()
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean =
        if (scrollY > 0) drawShifted(canvas, child, drawingTime) else drawBlock(canvas, child, drawingTime)

    /** Whether the player is Music Mode's dock right now, rather than lyrics floating on home. */
    val isPlayerDocked get() = isMusicMode && lyricsView.isDock

    /** A child, with the dock's surface under it when it is the docked player: the two always move, scale and fade as one. */
    private fun drawBlock(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child === lyricsView && isPlayerDocked) drawPlayerSurface(canvas)
        return super.drawChild(canvas, child, drawingTime)
    }

    private fun drawPlayerSurface(canvas: Canvas) {
        val radius = lyricsView.dockRadius
        // The dock is laid out at its resting place: ignore the block's transient drag/glide offset.
        surface.set(0f, lyricsView.top.toFloat(), width.toFloat(), height.toFloat())
        // Its surface runs on down past the screen's edge as home slides up: the widgets page is its body.
        // With no widgets there is nothing to be the body of, so it ends where it does, its lower corners rounding.
        if (!host.isPageEmpty) surface.bottom += scrollY
        val below = if (host.isPageEmpty) minOf(radius, scrollY.toFloat()) else 0f
        dockBackdrop.draw(canvas, wall, surface, radius, below, lyricsView.dockFill, lyricsView.dockBlur, lyricsView.alpha, scrollY.toFloat())
    }

    /** Where the player's surface is drawn this frame. */
    private val surface = RectF()

    /** Slid up, blocks melt away under the status bar rather than run through it. */
    private fun drawShifted(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val top = scrollY.toFloat()
        val clear = top + paddingTop
        if (child === wall) {
            val more = drawBlock(canvas, child, drawingTime)
            canvas.drawColor(veil)
            return more
        }
        if (child.y >= clear) return drawBlock(canvas, child, drawingTime)
        var save = canvas.save()
        canvas.clipRect(0f, clear, width.toFloat(), top + height)
        val more = drawBlock(canvas, child, drawingTime)
        canvas.restoreToCount(save)
        save = canvas.saveLayer(0f, top, width.toFloat(), clear, null)
        drawBlock(canvas, child, drawingTime)
        canvas.translate(0f, top)
        canvas.drawRect(0f, 0f, width.toFloat(), paddingTop.toFloat(), melt)
        canvas.restoreToCount(save)
        return more
    }

    fun motion(block: Block): BlockMotion = when {
        block.isClock -> clockMotion
        block.isNowPlaying -> nowPlayingMotion
        block.isLyrics -> lyricsMotion
        else -> groupMotions[block.group]
    }

    private fun view(block: Block): View = when {
        block.isClock -> clock
        block.isNowPlaying -> nowPlayingView
        block.isLyrics -> lyricsView
        else -> groupViews[block.group]
    }

    private fun slot(block: Block): Int = blocks.indexOf(block).coerceAtLeast(0)

    private fun lastPlaced(block: Block): Anchor? = when {
        block.isClock -> clockPlaced
        block.isNowPlaying -> nowPlayingPlaced
        block.isLyrics -> lyricsPlaced
        else -> groupPlaced.getOrNull(block.group)
    }

    private fun setPlaced(block: Block, anchor: Anchor) {
        when {
            block.isClock -> clockPlaced = anchor
            block.isNowPlaying -> nowPlayingPlaced = anchor
            block.isLyrics -> lyricsPlaced = anchor
            block.group in groupPlaced.indices -> groupPlaced[block.group] = anchor
        }
    }

    /** Where [block] sits now, in this orientation (and mode). */
    fun anchorOf(block: Block): Anchor {
        if (isMusicMode) return musicAnchors.at(block, isWide)
        val t = tokens ?: Globals.DEFAULT_TOKENS
        return if (block.isClock) t.clockAt(isWide) else groups.getOrNull(block.group)?.at(isWide) ?: t.appsAt(isWide)
    }

    /** Where [block] is drawn right now (moves, lifts and fit included), in this view's coordinates. */
    fun bounds(block: Block, out: RectF) {
        val v = view(block)
        out.set(0f, 0f, v.width.toFloat(), v.height.toFloat())
        v.matrix.mapRect(out)
        out.offset(v.left.toFloat(), v.top.toFloat())
    }

    /** Where [block] is laid out, at its fit, ignoring any motion. */
    fun layoutBounds(block: Block, out: RectF) {
        val k = slot(block)
        if (k in outs.indices) out.set(outs[k].rect)
    }

    private fun RectF.set(b: Placement.Box) = set(b.left, b.top, b.right, b.bottom)

    /** Whether [block] had to step aside for another: it isn't on its own spot. */
    fun isAside(block: Block): Boolean {
        val k = slot(block)
        if (k !in outs.indices || outs[k].rect.isEmpty) return false
        fill(null, null)
        Placement.place(box, reqs[k], own)
        return hypot(own.centerX - outs[k].rect.centerX, own.centerY - outs[k].rect.centerY) > 1f
    }

    private val own = Placement.Box()

    /**
     * Where [block] would stand at [anchor], into [out], the others stepping aside for it. False if it
     * doesn't fit there, or they can't make room without shrinking.
     */
    fun candidate(block: Block, anchor: Anchor, out: RectF): Boolean {
        if (tokens == null) return false
        resolve(block, anchor, probe)
        val k = slot(block)
        if (k !in probe.indices) return false
        out.set(probe[k].rect)
        if (probe[k].fit < 1f) return false
        for (i in probe.indices) if (i != k && probe[i].fit < outs[i].fit - FIT_SLACK) return false
        return true
    }

    /** Where a block of [size]'s size is held over the dock: across the middle, down on the screen's bottom edge. */
    fun overDock(size: RectF, out: RectF) {
        val left = (width - size.width()) / 2f
        out.set(left, height - size.height(), left + size.width(), height.toFloat())
    }

    /**
     * Where a clock [w] × [h] px could stand if home had one again: its own spot if that is free, else
     * the free grid point nearest it (or its own spot regardless, when none is). Its place goes into [out].
     */
    fun roomForClock(w: Float, h: Float, out: RectF): Anchor {
        val own = anchorOf(Block.Clock)
        fill(null, null)
        Placement.resolve(box, gap(), reqs, probe)
        val clock = Placement.Req(w, h)
        fun free(a: Anchor): Boolean {
            clock.fx = a.fx
            clock.fy = a.fy
            return Placement.isFree(box, gap(), clock, probe, probe.size)
        }
        var at = own
        if (!free(own)) {
            val g = grid()
            var least = Float.MAX_VALUE
            for (j in 0 until g.down) for (i in 0 until g.across) {
                val a = g.at(i, j)
                val away = hypot(a.fx - own.fx, a.fy - own.fy)
                if (away < least && free(a)) {
                    least = away
                    at = a
                }
            }
        }
        clock.fx = at.fx
        clock.fy = at.fy
        Placement.place(box, clock, spare.rect)
        out.set(spare.rect)
        return at
    }

    private val spare = Placement.Out()

    /** The clock itself, for the editor's piece-by-piece editing. */
    val clockView: ClockView get() = clock

    private val inverse = Matrix()
    private val point = FloatArray(2)

    /** ([x], [y]) in this view's coordinates, as a point inside the clock (its own coordinates). */
    fun toClock(x: Float, y: Float, out: PointF) {
        into(clock, x, y)
        out.set(point[0], point[1])
    }

    /** ([x], [y]) in this view's coordinates, into [v]'s own, left in [point]. */
    private fun into(v: View, x: Float, y: Float) {
        v.matrix.invert(inverse)
        point[0] = x - v.left
        point[1] = y - v.top
        inverse.mapPoints(point)
    }

    // ------------------------------------------------------------------ carrying onto home

    /** A picture of [item] as its group shows it, or as a plain row while it isn't on home (null: nothing to draw). */
    fun picture(item: SearchItem) =
        (groups.indexOfFirst { item.id in it.items }.let(groupViews::getOrNull) ?: painter).picture(item)

    /** Which side the group holding [item] lines up to: 0 left · 1 centre · 2 right (null: it isn't on home). */
    fun sideOf(item: SearchItem) = groups.indexOfFirst { item.id in it.items }.takeIf { it >= 0 }?.let { anchorOf(Block(it)).column }

    /** How much home scales its rows right now (the first group's fit, and a lift). */
    val rowScale get() = groupViews.firstOrNull()?.scaleX ?: 1f

    private val spot = RectF()

    /**
     * Where something dropped at ([x], [y]) in this view's coordinates would land: in a list group
     * near it, else (on empty home, clear of existing blocks) a new block at the grid point
     * nearest the finger; null over another block.
     */
    fun slotAt(x: Float, y: Float): Slot? {
        for (v in groupViews) {
            into(v, x, y)
            v.slotAt(point[0], point[1])?.let { return it }
        }
        for (b in blocks) {
            bounds(b, spot)
            if (spot.contains(x, y)) return null
        }
        val g = grid()
        var best = Float.MAX_VALUE
        var at = Anchor.TopLeft
        for (j in 0 until g.down) for (i in 0 until g.across) {
            val a = g.at(i, j)
            val d = hypot(Placement.anchorX(box, a.fx) - x, Placement.anchorY(box, a.fy) - y)
            if (d < best) {
                best = d
                at = a
            }
        }
        return Slot(groups.size, 0, at)
    }

    /** The grid point farthest from every block: where something new on home goes. */
    fun clearestAnchor(): Anchor {
        val g = grid()
        var best = -1f
        var at = Anchor.TopLeft
        for (j in 0 until g.down) for (i in 0 until g.across) {
            val a = g.at(i, j)
            val x = Placement.anchorX(box, a.fx)
            val y = Placement.anchorY(box, a.fy)
            var nearest = Float.MAX_VALUE
            for (b in blocks) {
                bounds(b, spot)
                nearest = minOf(nearest, hypot(spot.centerX() - x, spot.centerY() - y))
            }
            if (nearest > best) {
                best = nearest
                at = a
            }
        }
        return at
    }

    /** Opens a gap at [slot] and closes the one [carried] left (see [GroupView.hint]). */
    fun hint(slot: Slot?, carried: String?) {
        for (v in groupViews) v.hint(slot, carried, anchorOf(Block(v.index)).alignY)
    }

    fun endHint(hidden: String?) {
        for (v in groupViews) v.endHint(hidden)
    }

    // ------------------------------------------------------------------ group names

    val groupCount get() = groups.size

    fun nameOf(group: Int) = groups.getOrNull(group)?.name.orEmpty()

    /** [group] as it is kept: how it shows its things. */
    fun groupAt(group: Int) = groups.getOrNull(group)

    /** Where [group]'s icons stand, or null while it shows names. */
    fun iconsOf(group: Int) = groupViews.getOrNull(group)?.grid

    /** How much home scales [group] to fit it in. */
    fun scaleOf(group: Int) = groupViews.getOrNull(group)?.scaleX ?: 1f

    fun nameStepOf(group: Int) = groups.getOrNull(group)?.nameStep ?: 0

    fun showNameHints(on: Boolean) {
        for (v in groupViews) v.showNameHint(on)
    }

    /** Where [group]'s name is (or would go) drawn, in this view's coordinates; false if nowhere. */
    fun nameBounds(group: Int, out: RectF): Boolean {
        val v = groupViews.getOrNull(group) ?: return false
        if (!v.nameBounds(out)) return false
        v.matrix.mapRect(out)
        out.offset(v.left.toFloat(), v.top.toFloat())
        return true
    }

    /** Where the row showing [id] is drawn, in this view's coordinates; false if there is none. */
    fun rowBounds(id: String, out: RectF): Boolean {
        for (v in groupViews) {
            if (!v.rowBounds(id, out)) continue
            v.matrix.mapRect(out)
            out.offset(v.left.toFloat(), v.top.toFloat())
            return true
        }
        return false
    }

    /** A rect inside the clock (its own coordinates), in this view's coordinates; in place. */
    fun fromClock(r: RectF) {
        clock.matrix.mapRect(r)
        r.offset(clock.left.toFloat(), clock.top.toFloat())
    }

    /** The one block that stays lit while the rest are dimmed (null: they all dim). */
    private var lit: Block? = null

    /** 0 every block as it is … 1 all but [lit] faded back. */
    private val dim = Spring(DIM_PRECISION) { p ->
        val faded = 1f - (1f - Globals.Alpha.DIMMED) * p.coerceIn(0f, 1f)
        for (i in blocks.indices) view(blocks[i]).alpha = if (blocks[i] == lit) 1f else faded
    }

    /** Fades every block back but [except] (null: every one), or brings them all forward again. */
    fun dim(on: Boolean, except: Block? = null) {
        if (on) lit = except
        dim.animateTo(if (on) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    /** The fixed point on screen that [anchor] names. */
    fun anchorPoint(anchor: Anchor, out: PointF) {
        out.set(Placement.anchorX(box, anchor.fx), Placement.anchorY(box, anchor.fy))
    }

    /** The grid the editor offers: the user's ([want]) as far as it fits, on its side when the screen is wider than tall. */
    fun grid(want: Grid = tokens?.grid ?: Grid.DEFAULT): Grid = fitting(want).let { if (isWide) it.turned else it }

    /** [want] with as many of its dots as fit this screen at least [Globals.Space.GRID_MIN_STEP] apart. */
    fun fitting(want: Grid, wide: Boolean = isWide): Grid {
        val across = if (wide) box.height else box.width
        val down = if (wide) box.width else box.height
        return Grid(fitting(want.across, across), fitting(want.down, down))
    }

    private fun fitting(dots: Int, length: Float): Int {
        val step = Globals.Space.GRID_MIN_STEP * resources.displayMetrics.density
        val most = (length / step).toInt() + 1
        return if (dots <= most) dots else maxOf(Grid.FEWEST, if (most % 2 == 1) most else most - 1)
    }

    /** The box blocks stay inside, in this view's coordinates. */
    fun box(out: RectF) = out.set(box)

    /** Back to rest: no moves, no lifts (the launcher went to the background). */
    fun resetMotion() {
        clockMotion.reset()
        nowPlayingMotion.reset()
        lyricsMotion.reset()
        for (m in groupMotions) m.reset()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val wide = w > h
        val safeW = (w - paddingLeft - paddingRight).coerceAtLeast(1)
        val musicBlockW = if (wide) (safeW * WIDE_BLOCK_SHARE).toInt().coerceAtLeast(1) else safeW

        if (isMusicMode) {
            clock.column = musicAnchors.at(Block.Clock, wide).column
            val lyricsAnchor = musicAnchors.at(Block.Lyrics, wide)
            lyricsView.column = lyricsAnchor.column
            lyricsView.isDock = lyricsAnchor.isDock && liftedBlock != Block.Lyrics
            for ((g, v) in groupViews.withIndex()) v.column = musicAnchors.groupAt(g, wide).column
        } else {
            tokens?.let { t ->
                clock.column = t.clockAt(wide).column
                for ((g, v) in groupViews.withIndex()) {
                    v.column = (groups.getOrNull(g)?.at(wide) ?: t.appsAt(wide)).column
                }
            }
        }
        // Natural sizes; Placement shrinks a block that does not fit.
        wall.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        clock.measure(free, free)
        if (nowPlayingView.visibility != GONE) {
            nowPlayingView.measure(MeasureSpec.makeMeasureSpec(musicBlockW, MeasureSpec.AT_MOST), free)
        }
        if (lyricsView.visibility != GONE) {
            if (isMusicMode && lyricsView.isDock) {
                lyricsView.setDockInsets(paddingLeft, paddingRight, navBottom, gestureBottom)
                lyricsView.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), free)
            } else {
                lyricsView.setDockInsets(0, 0, 0, 0)
                lyricsView.measure(MeasureSpec.makeMeasureSpec(musicBlockW, MeasureSpec.AT_MOST), free)
            }
        }
        box.set(paddingLeft.toFloat(), paddingTop.toFloat(), (w - paddingRight).toFloat(), (h - paddingBottom).toFloat())
        val dots = fitting(tokens?.grid ?: Grid.DEFAULT, wide).let { if (wide) it.turned else it }
        for (v in groupViews) {
            v.setRoom(box.width, dots.across, box.height / (dots.down - 1))
            v.measure(free, free)
        }
        val toggleSize = (Globals.Space.MUSIC_TOGGLE * resources.displayMetrics.density).roundToInt()
        corner.measure(
            MeasureSpec.makeMeasureSpec(toggleSize, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(toggleSize, MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        wall.layout(0, 0, r - l, b - t)
        if (tokens == null) return
        resolve(if (trial == null) null else liftedBlock, trial, outs)
        // The dock arriving or leaving moves the box the others stand in: they glide, not jump.
        val boxMoved = lastBoxBottom != 0f && lastBoxBottom != box.bottom
        // A new anchor glides there from where the block was seen; other changes (size, style) just apply.
        for (i in blocks.indices) {
            val block = blocks[i]
            val at = anchorOf(block)
            val prev = lastPlaced(block)
            // In the finger's hand: it stays laid out where it was lifted, and the finger moves it from there.
            if (trial != null && block == liftedBlock) continue
            if (block.isLyrics && isMusicMode && lyricsView.isDock) {
                val lh = lyricsView.measuredHeight
                lyricsView.pivotX = width / 2f
                lyricsView.pivotY = lh.toFloat()
                lyricsMotion.fit = 1f
                lyricsView.layout(0, height - lh, width, height)
            } else {
                lay(view(block), at, outs[i], motion(block), prev != null && (prev != at || boxMoved || rearranged && block != liftedBlock))
            }
            setPlaced(block, at)
        }
        lastBoxBottom = box.bottom
        rearranged = false
        layoutCorner()
        onBlocksMoved?.invoke()
    }

    /** Places the corner icon at top-right (or top-left if a block sits in top-right). */
    private fun layoutCorner() {
        val tw = corner.measuredWidth
        val th = corner.measuredHeight
        val top = paddingTop
        val rightLeft = width - paddingRight - tw
        spot.set(rightLeft.toFloat(), top.toFloat(), (rightLeft + tw).toFloat(), (top + th).toFloat())
        var overlapsRight = false
        for (i in blocks.indices) {
            val b = outs[i].rect
            if (!b.isEmpty && spot.left < b.right && b.left < spot.right && spot.top < b.bottom && b.top < spot.bottom) {
                overlapsRight = true
                break
            }
        }
        corner.onRight = !overlapsRight
        val left = if (overlapsRight) paddingLeft else rightLeft
        corner.layout(left, top, left + tw, top + th)
    }

    /**
     * Lays [v] out at full size with its anchor-matching point on the resolved rect's, and scales it
     * by the fit about that point — so a fitted block shrinks towards its anchor.
     */
    private fun lay(v: View, anchor: Anchor, out: Placement.Out, motion: BlockMotion, glide: Boolean) {
        val px = out.rect.left + out.rect.width * anchor.alignX
        val py = out.rect.top + out.rect.height * anchor.alignY
        val pivotX = v.measuredWidth * anchor.alignX
        val pivotY = v.measuredHeight * anchor.alignY
        val left = (px - pivotX).roundToInt()
        val top = (py - pivotY).roundToInt()
        if (glide) motion.flip((left - v.left).toFloat(), (top - v.top).toFloat())
        v.pivotX = pivotX
        v.pivotY = pivotY
        motion.fit = out.fit
        v.layout(left, top, left + v.measuredWidth, top + v.measuredHeight)
    }

    /** Resolves every block into [into], the one put down last first; if [moved] is set, as if it had just been put down at [at]. */
    private fun resolve(moved: Block?, at: Anchor?, into: Array<Placement.Out>) {
        fill(moved, at)
        blockOrder.arrange(blocks, moved, isMusicMode, turns)
        for (i in turns.indices) {
            turnReqs[i] = reqs[turns[i]]
            turnOuts[i] = into[turns[i]]
        }
        val dots = grid()
        Placement.resolve(box, gap(), turnReqs, turnOuts, across = dots.across, down = dots.down)
    }

    private fun fill(moved: Block?, at: Anchor?) {
        // A docked player stands outside the grid: the blocks' box ends above it.
        val player = if (moved?.isLyrics == true && at != null) at else musicAnchors.at(Block.Lyrics, isWide)
        val docked = isMusicMode && lyricsView.visibility != GONE && player.isDock
        val bottomEdge = if (docked) height - lyricsView.dockHeight(navBottom) - gap() else (height - paddingBottom).toFloat()
        box.set(paddingLeft.toFloat(), paddingTop.toFloat(), (width - paddingRight).toFloat(), bottomEdge)
        for (i in blocks.indices) {
            val block = blocks[i]
            val v = view(block)
            val anchor = if (block == moved && at != null) at else anchorOf(block)
            val visible = v.visibility != GONE && !(block.isLyrics && lyricsView.isDock) && !(block == moved && anchor.isDock)
            reqs[i].apply {
                width = if (visible) v.measuredWidth.toFloat() else 0f
                height = if (visible) v.measuredHeight.toFloat() else 0f
                inset = when (v) {
                    is GroupView -> v.inset
                    is NowPlayingView -> v.inset
                    else -> 0f
                }
                fx = anchor.fx
                fy = anchor.fy
                alignX = anchor.alignX
                alignY = anchor.alignY
            }
        }
    }

    private fun gap() = Globals.Space.CLOCK_GAP * resources.displayMetrics.density

    // ------------------------------------------------------------------ down for search, up for widgets

    /**
     * Shared by intercept and touch: decides when a press becomes a drag, and of what. With the widgets
     * page up, any vertical drag moves it.
     */
    private fun track(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                pull = Pull.NONE
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                val dy = e.y - downY
                if (pull == Pull.NONE && abs(dy) > touchSlop && abs(dy) > abs(e.x - downX)) {
                    pull = when {
                        host.isWidgetsOpen || (dy < 0 && host.hasWidgets) -> Pull.WIDGETS
                        dy > 0 -> Pull.SEARCH
                        else -> Pull.NONE
                    }
                    if (pull != Pull.NONE) downY = e.y
                }
            }
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        track(e)
        return pull != Pull.NONE
    }

    /** Holding still on the empty background opens the editor, or, slid up, offers what the widgets page does. */
    private val editHold = Runnable {
        tapping = false
        feel(Haptic.Lift)
        if (host.isWidgetsOpen) host.heldPage(downX, downY) else host.openEditor()
    }

    /** The finger came down on empty home and has neither moved nor held: letting go is a tap, which slides the widgets page away. */
    private var tapping = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tapping = true
                // A hold on the gesture bar is the system's.
                if (e.y < height - gestureBottom) postDelayed(editHold, Globals.Motion.LIFT_DELAY)
            }
            MotionEvent.ACTION_MOVE -> {
                track(e)
                if (abs(e.x - downX) > touchSlop || abs(e.y - downY) > touchSlop || pull != Pull.NONE) {
                    tapping = false
                    removeCallbacks(editHold)
                }
                when (pull) {
                    Pull.SEARCH -> host.dragSearch(e.y - downY)
                    Pull.WIDGETS -> host.dragWidgets(downY - e.y)
                    Pull.NONE -> Unit
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> removeCallbacks(editHold)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(editHold)
                val tracker = velocity
                tracker?.computeCurrentVelocity(MILLIS_PER_SECOND)
                val speed = if (tracker != null && e.actionMasked == MotionEvent.ACTION_UP) tracker.yVelocity else 0f
                when (pull) {
                    Pull.SEARCH -> host.releaseSearch(speed)
                    Pull.WIDGETS -> host.releaseWidgets(speed)
                    Pull.NONE -> if (tapping && e.actionMasked == MotionEvent.ACTION_UP && host.isWidgetsOpen) host.closeWidgets()
                }
                pull = Pull.NONE
                tapping = false
                tracker?.recycle()
                velocity = null
            }
        }
        return true
    }

    private companion object {
        /** Fits closer than this are the same. */
        const val FIT_SLACK = 0.01f
        const val MUSIC = "music"
        const val MILLIS_PER_SECOND = 1000
        const val DIM_PRECISION = 0.005f
        const val MUSIC_SCALE_FROM = 0.94f
        const val WIDE_BLOCK_SHARE = 0.46f

        /** The last block's focus is this far behind the first's, as a share of the pull. */
        const val FOCUS_LAG = 0.45f

        /** Arriving, blocks start this far in, each this much after the one before. */
        const val BLOCKS_FROM = 0.3f
        const val BLOCK_LAG = 0.06f
    }
}
