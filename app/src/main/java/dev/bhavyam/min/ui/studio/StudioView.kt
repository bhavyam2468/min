package dev.bhavyam.min.ui.studio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.graphics.RectF
import android.text.format.DateFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.clock.ClockSpec
import dev.bhavyam.min.clock.ClockText
import dev.bhavyam.min.clock.Field
import dev.bhavyam.min.clock.Piece
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.groups.GroupLook
import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.groups.IconTint
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.names.KeptFiles
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Anchor
import dev.bhavyam.min.theme.ButtonVariant
import dev.bhavyam.min.theme.DesignFile
import dev.bhavyam.min.theme.Grid
import dev.bhavyam.min.theme.SavedDesign
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.ThemeStore
import dev.bhavyam.min.theme.Tokens
import dev.bhavyam.min.theme.WallFx
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.home.Block
import dev.bhavyam.min.ui.home.ClockView
import dev.bhavyam.min.ui.home.HomeView
import dev.bhavyam.min.ui.popup.MenuOption
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * The home editor: Token Studio's idea, played on home itself. This view is a transparent layer
 * of chrome over the real home screen; where a finger lands decides what it edits —
 *
 *  - the background: glide ↕ how light it is, or how much of an effect the wallpaper wears, ↔ along no
 *    wallpaper and the effects; hold, then glide, ↔ its hue and ↕ its saturation; double-tap to pick a
 *    wallpaper; pinch to scale everything;
 *  - a group (or the player): glide ↕ vividness, ↔ typeface; tap
 *    for the next button style; its sides, ends and corners set padding, spacing and radius; pinch
 *    to resize the rows; tap its name to rename it, pinch the name to size it on its own;
 *  - the clock: tap for its typeface, glide for weight, its sides set letter spacing, its top and
 *    bottom line spacing, its corners (or a pinch) its size; double-tap to go inside and edit its
 *    pieces one by one (form, size, weight, colour, order, lines), adding more from a tray beside it;
 *  - hold the clock or a group to lift it, drag, and it snaps onto the grid.
 *
 * Every change restyles home live. The only chrome is [ToolPuck]: one handle that opens into done,
 * undo, redo, grid density, surprise, reset and settings, and that floats over home without moving it.
 */
@SuppressLint("ViewConstructor")
class StudioView(
    context: Context,
    private val themes: ThemeStore,
    private val settings: SettingsStore,
    private val home: HomeView,
    private val onClose: () -> Unit,
    private val onSettings: () -> Unit,
    private val onPickWallpaper: () -> Unit,
    /** An effect was put on a wallpaper min has no picture of to draw it on. */
    private val onNeedsPhoto: () -> Unit,
    private val onMenu: (List<MenuOption>, View) -> Unit,
) : FrameLayout(context), Themed {

    private val d = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val doubleTapMillis = ViewConfiguration.getDoubleTapTimeout().toLong()

    private val outlines = OutlineView(context, home, settings)
    private val lostClock = LostClock(context, settings, home) { spec, at ->
        jump(themes.tokens.placedClock(home.isWide, at).copy(clock = spec))
        home.motion(Block.Clock).pop()
    }
    private val cue = CueView(context, settings)
    private val whisper = TextView(context).apply {
        text = "Touch anything to change it · hold to move it"
        gravity = Gravity.CENTER
    }

    private val app = MinApp.of(context)
    private val groups = app.groups
    private val savedDesigns = app.designs
    private val designAnchor = RectF()
    private val done = ToolButton(context, Icons.check, null, "Done", settings).apply { setOnClickListener { onClose() } }
    private val undo = ToolButton(context, Icons.undo, null, "Undo", settings).apply {
        setOnClickListener {
            val prev = history?.undo()
            if (prev != null) {
                feel(Haptic.Step)
                step(prev)
            } else {
                feel(Haptic.No)
            }
        }
    }
    private val redo = ToolButton(context, Icons.redo, null, "Redo", settings).apply {
        setOnClickListener {
            val next = history?.redo()
            if (next != null) {
                feel(Haptic.Step)
                step(next)
            } else {
                feel(Haptic.No)
            }
        }
    }
    private val musicMode = ToolButton(context, Icons.music, null, "Music mode", settings).apply {
        setOnClickListener {
            val next = !settings[SettingsRegistry.MUSIC_MODE]
            feel(if (next) Haptic.On else Haptic.Off)
            settings[SettingsRegistry.MUSIC_MODE] = next
            syncMusicMode()
        }
    }
    private val designs = ToolButton(context, Icons.bookmark, null, "Designs", settings).apply { setOnClickListener { toggleDesigns() } }
    private val grid = ToolButton(context, Icons.grid, themes.tokens.grid.label, "Grid", settings).apply { setOnClickListener { nextGrid() } }
    private val shuffle = ToolButton(context, Icons.shuffle, null, "Surprise me", settings).apply { setOnClickListener {
        groups.shareLook()
        jump(Tokens.random(themes.tokens))
    } }
    private val reset = ToolButton(context, Icons.reset, null, "Reset", settings).apply {
        setOnClickListener {
            home.blockOrder.clear(home.isMusicMode)
            if (home.isMusicMode) {
                home.resetMusicAnchors()
                jump(themes.tokens.copy(wallFx = WallFx()))
            } else {
                groups.shareLook()
                jump(Globals.DEFAULT_TOKENS)
            }
        }
    }
    private val more = ToolButton(context, Icons.sliders, null, "Settings", settings).apply { setOnClickListener { onSettings() } }
    private val puck = ToolPuck(context, settings, app.prefs, listOf(done, musicMode, undo, redo, designs, grid, shuffle, reset, more))
    private val designTray = DesignTray(
        context, settings, themes.fonts,
        onPick = ::pickDesign,
        onSave = ::saveDesign,
        onHold = ::holdDesign,
        photoOf = ::smallPhoto,
    )

    /** The grid's dots show and every touch sets the grid ([Zone.Grid]), until a tap on home. */
    private var gridding = false

    private val pieceEditor = PieceTextEditor(context, ::onPieceText, ::closePieceText)

    // editing inside the clock: its pieces, the tray of fields it lacks, and a piece being carried
    private var inside = false
    private var exitOnTap = false
    private val local = PointF()
    private val pieceRects = Array(MAX_PIECES) { RectF() }
    private var tray: List<OutlineView.TrayItem> = emptyList()
    private var carrying: Piece? = null
    private var carryText = ""
    private var carryLine = -1
    private var carryIndex = -1
    private var carryRemoves = false
    private val slot = ClockView.Slot()
    private val caret = RectF()
    private var editingText: Hit? = null

    /** The group whose name the finger went down on (−1: none), and the one being named (−1: none). */
    private var naming = -1
    private var editingName = -1

    /** The group whose name two fingers are sizing (−1: none), and its size step when they landed. */
    private var pinchingName = -1
    private var nameStart = 0

    /** The icon grid a drag on its edge began with: the columns really shown, not more than there are icons. */
    private var iconsStart: HomeGroup? = null
    private val pieceLift = Runnable { liftPiece() }

    private var history: StudioHistory? = null

    // the edit in progress
    private var hit: Hit? = null
    private var start: Tokens = themes.tokens
    private val drag = Drag()
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    /** The direction a one-way glide ([Zone.oneAxis]) keeps to, decided as it starts: [ACROSS] or [ALONG]. */
    private var axis = ACROSS

    // a value glide ([Zone.glides]): finger travel scaled by its speed (dp), and that speed (dp/ms)
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L
    private var glideX = 0f
    private var glideY = 0f
    private var velX = 0f
    private var velY = 0f

    // after the finger lets go, the glide coasts on from where it was, the way it was going
    private var coastX = 0f
    private var coastY = 0f
    private var coastDirX = 0f
    private var coastDirY = 0f
    private val coast = Spring(COAST_PRECISION, ::coastTo).also { it.onRest = ::endCoast }
    private var pinchSpan = 0f
    private var whisperGone = false
    private val rect = RectF()

    // moving a block
    private var lifted: Block? = null

    /** Whether it had stepped aside for another when it was lifted. */
    private var liftedAside = false
    private val liftHome = RectF()
    // every grid point (and the block's own spot, if a denser grid put it off this one)
    private val spots = arrayOfNulls<Anchor>(MAX_SPOTS)
    private val targets = Array(MAX_SPOTS) { RectF() }
    private val dots = Array(MAX_SPOTS) { PointF() }
    private val homeBox = RectF()
    private val whisperAt = PointF()
    private val free = BooleanArray(MAX_SPOTS)
    private var spotCount = 0
    private var snapped = -1
    private var blockedSpot = -1
    private val liftTimer = Runnable { lift() }

    /**
     * A single tap on the clock, a group or the background waits out the double-tap window (on the
     * clock it then changes the typeface, on a group its style, or its icons' colour): a second tap
     * opens the clock's pieces, turns a group's names to icons and back, or picks a wallpaper.
     */
    private var tapPending: Hit? = null
    private val singleTap = Runnable {
        val h = tapPending ?: return@Runnable
        tapPending = null
        val group = h.block?.takeIf { it.isGroup }?.group
        if (group != null && home.groupAt(group)?.form?.hasIcons == true) nextTint(group)
        else h.zone.tap(tokensOf(h.block), h)?.let { edit(h, it) }
        keepLook()
        h.block?.let { home.motion(it).pop() }
        post(::commit)
    }

    private val whisperFade = Spring(PRECISION) {
        whisper.alpha = it.coerceIn(0f, 1f)
        whisper.translationY = (it - 1f) * WHISPER_RISE * d
    }
    private val linger = Runnable { endFocus() }

    /** Editor in/out: chrome slides in from the edges and home makes room for it. */
    private val presence = Spring(PRECISION, ::applyPresence)

    var isOpen = false
        private set

    init {
        visibility = GONE
        addView(outlines)
        addView(lostClock, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(cue)
        addView(whisper, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP))
        addView(puck)
        addView(designTray)
        addView(pieceEditor, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        puck.onExpandChanged = { expanded ->
            if (!expanded) designTray.show(false)
        }
        puck.onMoved = {
            if (designTray.isOpen) {
                puck.toolBounds(designs, designAnchor)
                designTray.follow(designAnchor, puck.isOnRight)
            }
        }
        home.onBlocksMoved = {
            if (visibility == VISIBLE) {
                if (inside) refreshInside() else outlines.invalidate()
                lostClock.place(isOpen && !inside)
                if (lifted == null) puck.avoid(blockRects())
            }
        }
    }

    /** The phone was turned: another look is on, with steps of its own to undo. */
    fun turned() {
        if (!isOpen) return
        cancelGesture()
        exitClock()
        endGrid()
        endFocus()
        designTray.show(false)
        history = StudioHistory(snapshot())
        syncHistory()
    }

    /** Opens on the saved designs (one was just added from a file). */
    fun openDesigns() {
        post {
            puck.expand(true)
            if (!designTray.isOpen) post(::toggleDesigns)
        }
    }

    fun open() {
        isOpen = true
        app.wallpaper.keep() // to come back to, if a design brings another
        history = StudioHistory(snapshot())
        syncHistory()
        syncMusicMode()
        lostClock.remember(themes.tokens.clock)
        askedForPhoto = false
        visibility = VISIBLE
        home.setStudioEditing(true)
        home.showNameHints(true)
        post {
            puck.avoid(blockRects())
            placeWhisper()
            lostClock.place(true)
        }
        whisperGone = false
        whisperFade.snapTo(1f)
        presence.animateTo(1f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    /** Updates active highlight of the Music Mode tool button in [ToolPuck] (always visible in the palette). */
    fun syncMusicMode() {
        val on = settings[SettingsRegistry.MUSIC_MODE]
        musicMode.visibility = VISIBLE
        musicMode.active = on
        puck.syncTools()
    }

    fun close() {
        isOpen = false
        home.setStudioEditing(false)
        home.showNameHints(false)
        designTray.show(false)
        exitClock()
        endGrid()
        lostClock.place(false)
        cancelGesture()
        endFocus()
        app.wallpaper.keepOnly(savedDesigns.photos)
        if (home.isMusicMode && app.musicLook.hasArt) app.musicLook.syncWallpaperNow()
        presence.animateTo(0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    /** Gone at once (the launcher went to the background). */
    fun reset() {
        isOpen = false
        home.setStudioEditing(false)
        home.showNameHints(false)
        designTray.show(false)
        exitClock()
        endGrid()
        lostClock.place(false)
        cancelGesture()
        endFocus()
        presence.snapTo(0f)
        home.resetMotion()
    }

    /** Back: the clock sheet or design tray first, then the editor itself. */
    fun back(): Boolean = when {
        editingText != null || editingName >= 0 -> { pieceEditor.finish(); true }
        designTray.isOpen -> { designTray.show(false); true }
        inside -> { exitClock(); true }
        gridding -> { endGrid(); true }
        isOpen -> { onClose(); true }
        else -> false
    }

    private fun applyPresence(p: Float) {
        alpha = p.coerceIn(0f, 1f)
        if (p <= 0f && !isOpen) {
            visibility = GONE
            history = null
        }
    }

    // ------------------------------------------------------------------ editing

    /** The block and part under ([x], [y]); a block the point is inside wins over one it's merely near. */
    private fun locate(x: Float, y: Float): Pair<Block?, Part> {
        var near: Pair<Block, Part>? = null
        for (block in home.blocks) {
            home.bounds(block, rect)
            val part = Part.at(rect, x, y, Globals.Space.TOUCH_EDGE * d, Globals.Space.TOUCH_EDGE * d / 2) ?: continue
            if (rect.contains(x, y)) return block to part
            if (near == null) near = block to part
        }
        return near ?: (null to Part.Body)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stopCoast()
                startGlide(e)
                down(e.x, e.y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2 && lifted == null) startPinch(e)
            MotionEvent.ACTION_MOVE -> move(e)
            MotionEvent.ACTION_UP -> if (!coasting(e)) up()
            MotionEvent.ACTION_CANCEL -> {
                cancelGesture()
                finishEdit()
            }
        }
        return true
    }

    private fun down(x: Float, y: Float) {
        removeCallbacks(linger)
        designTray.show(false)
        if (gridding) {
            downOnGrid(x, y)
            return
        }
        puck.expand(false)
        pieceEditor.finish()
        if (inside) {
            downInside(x, y)
            return
        }
        naming = nameAt(x, y)
        pinchingName = -1
        downX = x
        downY = y
        dragging = false
        pinchSpan = 0f
        val (block, part) = locate(x, y)
        start = tokensOf(block)
        hit = Hit(Zone.of(block, part, icons = block != null && block.isGroup && home.iconsOf(block.group) != null, docked = home.isPlayerDocked), block, part)
        iconsStart = block?.takeIf { it.isGroup }?.let { b -> home.groupAt(b.group)?.let { g -> home.iconsOf(b.group)?.let { g.copy(columns = minOf(it.columns, it.count)) } } }
        if (block != null) {
            home.bounds(block, rect)
            drag.width = rect.width() / d
            drag.height = rect.height() / d
            if (block.isGroup) drag.give = giveOf(block, part)
        }
        if (part == Part.Body) postDelayed(liftTimer, Globals.Motion.LIFT_DELAY)
        dismissWhisper()
        focus()
    }

    /**
     * How far (dp of [Drag]) the held end of a group moves for a whole step of its rows' padding, all its
     * rows giving way at once: so the edge stays under the finger. Held at the end it stands on, both move.
     */
    private fun giveOf(block: Block, part: Part): Float {
        val theme = home.themeOf(block.group) ?: return 1f
        val rows = (home.groupAt(block.group)?.items?.size ?: 1).coerceAtLeast(1)
        val fixed = home.anchorOf(block).alignY
        val share = maxOf(if (part.sy > 0) 1f - fixed else fixed, HALF)
        var each = 2f * Globals.Space.ROW_EM * rows
        if (theme.appStyle.hasShape) each += (rows - 1) * Globals.Space.APP_ROW_GAP / Globals.DEFAULT_TOKENS.padY
        return theme.em(theme.tokens.appSize * each) * share * home.scaleOf(block.group) / d * TOUCH_GAIN
    }

    /** A second finger turns any gesture into a pinch on what the first one touched. */
    private fun startPinch(e: MotionEvent) {
        removeCallbacks(liftTimer)
        pinchSpan = span(e)
        start = tokensOf(hit?.block)
        removeCallbacks(pieceLift)
        if (naming >= 0) {
            pinchingName = naming
            nameStart = home.nameStepOf(naming)
        }
        val block = hit?.block
        if (hit?.zone != Zone.Piece) hit = Hit(Zone.pinchOf(block), block)
        dragging = true
    }

    private fun move(e: MotionEvent) {
        if (carrying != null) {
            moveCarry(e.x, e.y)
            return
        }
        val h = hit ?: return
        if (lifted != null) {
            moveLifted(e.x, e.y)
            return
        }
        if (pinchSpan > 0f) {
            if (e.pointerCount >= 2 && pinchingName >= 0) {
                val steps = (ln(span(e) / pinchSpan) / ln(Globals.Type.NAME_STEP_RATIO)).roundToInt()
                groups.resizeName(pinchingName, nameStart + steps)
            } else if (e.pointerCount >= 2) {
                h.zone.pinch(start, span(e) / pinchSpan, h)?.let { edit(h, it) }
                focus()
            }
            return // one finger left after a pinch: wait for the lift
        }
        track(e)
        if (!dragging && hypot(e.x - downX, e.y - downY) > touchSlop) {
            dragging = true
            axis = if (abs(e.x - downX) >= abs(e.y - downY)) ACROSS else ALONG
            removeCallbacks(liftTimer)
            removeCallbacks(pieceLift)
            parent.requestDisallowInterceptTouchEvent(true)
            }
        if (!dragging) return
        drag.dx = if (h.zone.oneAxis && axis == ALONG) 0f else if (h.zone.glides(true, start)) glideX else (e.x - downX) / d * TOUCH_GAIN
        drag.dy = if (h.zone.oneAxis && axis == ACROSS) 0f else if (h.zone.glides(false, start)) glideY else (e.y - downY) / d * TOUCH_GAIN
        if (h.zone == Zone.IconColumns || h.zone == Zone.IconSpread) {
            glideIcons(h, e.x, e.y)
            return
        }
        cue.follow(h.zone, h.part, e.x, e.y, across = axis == ACROSS)
        if (h.zone == Zone.Grid) {
            glideGrid(h, e.x, e.y)
            return
        }
        var next = h.zone.drag(drag, start, h)
        if (h.zone == Zone.Background && app.musicLook.hasArt && next.wallFocus == 0) {
            next = next.copy(wallFocus = 1)
        }
        if (stepped(next, tokensOf(h.block))) feel(Haptic.Step)
        edit(h, next)
        focus()
    }

    /**
     * The finger moved during a value glide: the move counts for less when slow (fine control) and
     * for more when fast (one flick sweeps the whole range), like a pointer's acceleration.
     */
    private fun track(e: MotionEvent) {
        val dt = (e.eventTime - lastTime).coerceAtLeast(1L).toFloat()
        val mx = (e.x - lastX) / d * TOUCH_GAIN
        val my = (e.y - lastY) / d * TOUCH_GAIN
        velX += (mx / dt - velX) * SPEED_SMOOTHING
        velY += (my / dt - velY) * SPEED_SMOOTHING
        val gain = gainAt(hypot(velX, velY))
        glideX += mx * gain
        glideY += my * gain
        lastX = e.x
        lastY = e.y
        lastTime = e.eventTime
    }

    private fun startGlide(e: MotionEvent) {
        lastX = e.x
        lastY = e.y
        lastTime = e.eventTime
        glideX = 0f
        glideY = 0f
        velX = 0f
        velY = 0f
    }

    private fun gainAt(speed: Float) = (speed / NATURAL_SPEED).coerceIn(PRECISE_GAIN, FAST_GAIN)

    /**
     * A value glide let go while still moving: it coasts on, further the faster it went, and settles.
     * Only the way that glides coasts; what steps stays where the finger left it. Returns whether it
     * coasts; the edit ends when it settles.
     */
    private fun coasting(e: MotionEvent): Boolean {
        val h = hit ?: return false
        if (!dragging || lifted != null || carrying != null || pinchSpan > 0f) return false
        if (e.eventTime - lastTime > STILL_MILLIS) return false
        val vx = if ((h.zone.oneAxis && axis == ALONG) || !h.zone.glides(true, start)) 0f else velX
        val vy = if ((h.zone.oneAxis && axis == ACROSS) || !h.zone.glides(false, start)) 0f else velY
        val v = hypot(vx, vy)
        if (v < COAST_MIN_SPEED) return false
        removeCallbacks(liftTimer)
        removeCallbacks(pieceLift)
        val speed = v * gainAt(v)
        coastX = drag.dx
        coastY = drag.dy
        coastDirX = vx / v
        coastDirY = vy / v
        coast.snapTo(0f)
        coast.animateTo(speed * COAST_MILLIS, settings.spring(SettingsRegistry.CONTROL_MOTION), speed * MILLIS_PER_SECOND)
        return true
    }

    private fun coastTo(travel: Float) {
        val h = hit ?: return
        drag.dx = coastX + coastDirX * travel
        drag.dy = coastY + coastDirY * travel
        var next = h.zone.drag(drag, start, h)
        if (h.zone == Zone.Background && app.musicLook.hasArt && next.wallFocus == 0) {
            next = next.copy(wallFocus = 1)
        }
        if (stepped(next, tokensOf(h.block))) feel(Haptic.Step)
        edit(h, next)
    }

    private fun endCoast() {
        cue.hide()
        finishEdit()
    }

    /** A new touch, or the editor going away, stops a coasting glide where it is and keeps it. */
    private fun stopCoast() {
        if (!coast.isRunning) return
        coast.snapTo(coast.value)
        endCoast()
    }

    /** Whether an edit moved something that steps (a typeface, a style, along the wallpaper's effects, the glass's reeds, the clock): a tick. */
    private fun stepped(a: Tokens, b: Tokens) =
        a.clock != b.clock || a.font != b.font || a.appStyle != b.appStyle ||
            a.nowPlayingStyle != b.nowPlayingStyle || a.nowPlayingFont != b.nowPlayingFont || a.lyricsStyle != b.lyricsStyle || a.lyricsTone != b.lyricsTone ||
            a.wallFocus != b.wallFocus || WallFx.reeds(a.wallFx.glass) != WallFx.reeds(b.wallFx.glass)

    private fun up() {
        cue.hide()
        removeCallbacks(liftTimer)
        removeCallbacks(pieceLift)
        if (carrying != null) {
            dropCarry()
            finishEdit()
            return
        }
        if (inside && exitOnTap && !dragging) {
            exitClock()
            return
        }
        val h = hit
        when {
            lifted != null -> drop()
            h == null || dragging -> Unit
            h.zone == Zone.Grid -> endGrid()
            naming >= 0 -> openName(naming)
            h.zone == Zone.Typeface && h.block?.isClock == true || h.zone == Zone.Background || h.zone == Zone.AppColor -> if (tapPending?.zone == h.zone && tapPending?.block == h.block) {
                removeCallbacks(singleTap)
                tapPending = null
                if (h.zone != Zone.AppColor) endFocus()
                if (h.zone == Zone.Typeface) enterClock()
                else if (h.zone == Zone.AppColor) nextForm(h)
                else if (home.isMusicMode) feel(Haptic.No)
                else onPickWallpaper()
            } else {
                removeCallbacks(singleTap)
                tapPending = h
                postDelayed(singleTap, doubleTapMillis)
            }
            h.zone == Zone.Piece && isTyped(h) -> openPieceText(h)
            else -> h.zone.tap(tokensOf(h.block), h)?.let { next ->
                edit(h, next)
                h.block?.let { home.motion(it).pop() }
            }
        }
        finishEdit()
    }

    // ------------------------------------------------------------------ one group's own look

    /** The look being tried on a group that isn't the first, kept once the edit ends. */
    private var trying: GroupLook? = null
    private var tryingOn = -1

    /** What [block] wears: the tokens, in a group's own look if it has one. */
    private fun tokensOf(block: Block?): Tokens {
        val group = block?.takeIf { it.isGroup }?.group ?: return themes.tokens
        val look = if (group == tryingOn) trying else groups.all.getOrNull(group)?.look
        return look?.on(themes.tokens) ?: themes.tokens
    }

    /**
     * [next] is what a gesture on [h] makes of the tokens. The first group's look is the tokens' own
     * (search and settings follow it), so the others let go of it first; any other group only changes itself.
     */
    private fun edit(h: Hit, next: Tokens) {
        val group = h.block?.takeIf { it.isGroup }?.group
        when {
            group == null -> themes.update(next)
            next == tokensOf(h.block) -> Unit
            group == 0 -> {
                groups.partLooks(themes.tokens)
                themes.update(next)
            }
            else -> {
                if (next.chroma != themes.tokens.chroma) themes.update(themes.tokens.copy(chroma = next.chroma))
                val look = GroupLook.of(next)
                trying = look
                tryingOn = group
                home.tryLook(group, look)
                home.themeOf(group)?.let(cue::applyTheme)
            }
        }
    }

    private fun keepLook() {
        val look = trying ?: return
        val group = tryingOn
        trying = null
        tryingOn = -1
        groups.restyle(group) { it.copy(look = look) }
    }

    /** Double-tapped a group: names, icons with names, icons alone, and round again. */
    private fun nextForm(h: Hit) {
        val block = h.block ?: return
        feel(Haptic.Step)
        groups.restyle(block.group) { it.copy(form = it.form.next) }
        home.motion(block).pop()
    }

    /** The icons' next colour. On a filled button the accent would be the text's own, so it is passed over. */
    private fun nextTint(group: Int) {
        feel(Haptic.Step)
        val filled = ButtonVariant.entries[tokensOf(Block(group)).appStyle].isFilled
        val offered = IconTint.entries.filter { it != IconTint.Accent || !filled }
        groups.restyle(group) { it.copy(tint = offered[(offered.indexOf(it.tint) + 1) % offered.size]) }
    }

    /**
     * Icons alone, pulled by an edge that keeps to the finger: a side takes another column in each
     * time it passes one (or drops the outermost), the top and bottom draw the icons together or
     * apart, as far as home's dots stand.
     */
    private fun glideIcons(h: Hit, x: Float, y: Float) {
        val block = h.block ?: return
        val grid = home.iconsOf(block.group) ?: return
        val was = iconsStart ?: return
        if (h.zone == Zone.IconColumns) {
            val anchor = home.anchorOf(block).column
            // Pulled from the middle, both sides move, so each counts for half.
            val reach = grid.pitchX * home.scaleOf(block.group) / if (anchor == 1) 2f else 1f
            val columns = (was.columns + (h.part.sx * (x - downX) / reach).roundToInt()).coerceIn(1, grid.count)
            restyleIcons(block.group) { it.copy(columns = columns) }
        } else {
            val spread = (was.spread + (h.part.sy * (y - downY) / (SPREAD_STEP_DP * d)).roundToInt()).coerceIn(HomeGroup.SPREAD_MIN, HomeGroup.SPREAD_MAX)
            restyleIcons(block.group) { it.copy(spread = spread) }
        }
        val now = home.groupAt(block.group) ?: return
        cue.note = if (h.zone == Zone.IconColumns) "${now.columns} × ${(grid.count + now.columns - 1) / now.columns}" else "Spacing ${now.spread - HomeGroup.SPREAD_MIN}"
        cue.follow(h.zone, h.part, x, y)
        focus()
    }

    private fun restyleIcons(group: Int, edit: (HomeGroup) -> HomeGroup) {
        val before = home.groupAt(group)
        groups.restyle(group, edit)
        if (home.groupAt(group) != before) feel(Haptic.Step)
    }

    private fun span(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    // ------------------------------------------------------------------ moving a block

    /**
     * Held still long enough: the block lifts, and the spots it can go to appear. The background
     * held turns to the colour instead.
     */
    private fun lift() {
        val h = hit ?: return
        val block = h.block ?: return holdBackground(h)
        lifted = block
        home.setLifted(block)
        feel(Haptic.Lift)
        home.layoutBounds(block, liftHome)
        liftedAside = home.isAside(block)
        val current = home.anchorOf(block).takeUnless { liftedAside }
        val g = home.grid()
        spotCount = 0
        snapped = -1
        blockedSpot = -1
        for (j in 0 until g.down) for (i in 0 until g.across) addSpot(block, g.at(i, j), current)
        if (block.isLyrics && home.isMusicMode) addDock(current)
        if (current == null) addStay() else if (snapped < 0) addSpot(block, current, current)
        home.motion(block).lift(true)
        hit = h.copy(zone = Zone.Move, anchor = current)
        home.box(homeBox)
        outlines.dots.show(dots, free, spotCount, liftHome.centerX(), liftHome.centerY(), homeBox)
        outlines.dots.snap(snapped)
        focus()
    }

    private fun holdBackground(h: Hit) {
        removeCallbacks(singleTap)
        tapPending = null
        feel(Haptic.Lift)
        val zone = if (app.musicLook.hasArt || home.isMusicMode) Zone.MusicTint else Zone.Hue
        hit = h.copy(zone = zone)
        // Which way it is glided from here says what of the colour changes.
        dragging = false
        parent.requestDisallowInterceptTouchEvent(true)
        cue.follow(zone, h.part, downX, downY, across = true)
    }

    private fun addSpot(block: Block, a: Anchor, current: Anchor?) {
        val k = spotCount++
        spots[k] = a
        val fits = home.candidate(block, a, targets[k])
        home.anchorPoint(a, dots[k])
        val here = a == current
        free[k] = here || fits
        if (here) snapped = k
    }

    /** A block that had stepped aside can be put back where it stands, still aside: its own spot stays its own. */
    private fun addStay() {
        val k = spotCount++
        spots[k] = null
        targets[k].set(liftHome)
        dots[k].set(liftHome.centerX(), liftHome.centerY())
        free[k] = true
        snapped = k
    }

    /** The player's one spot that is not a dot of the grid: past them all, flat on the bottom edge. It is always free. */
    private fun addDock(current: Anchor?) {
        val k = spotCount++
        spots[k] = Anchor.Dock
        home.overDock(liftHome, targets[k])
        dots[k].set(targets[k].centerX(), targets[k].bottom - Globals.Space.ANCHOR_DOT * d)
        free[k] = true
        if (current?.isDock == true) snapped = k
    }

    /**
     * The block follows the finger, drawn towards a spot it comes close to, more the closer it is; how
     * far that reaches follows the user's feel for moving things. The others make room for it meanwhile.
     */
    private fun moveLifted(x: Float, y: Float) {
        val block = lifted ?: return
        val fx = x - downX
        val fy = y - downY
        val cx = liftHome.centerX() + fx
        val cy = liftHome.centerY() + fy
        var nearest = 0
        var best = Float.MAX_VALUE
        var nearestBlocked = -1
        var bestBlocked = Float.MAX_VALUE
        for (i in 0 until spotCount) {
            val dist = hypot(targets[i].centerX() - cx, targets[i].centerY() - cy)
            if (!free[i]) {
                if (dist < bestBlocked) {
                    bestBlocked = dist
                    nearestBlocked = i
                }
                continue
            }
            // On a tie the last one: where a block that had stepped aside stands.
            if (dist <= best) {
                best = dist
                nearest = i
            }
        }
        val reachPx = (Globals.Space.MAGNET_CALM + (Globals.Space.MAGNET_SNAPPY - Globals.Space.MAGNET_CALM) * settings.pace(SettingsRegistry.FEEL_MOVING)) * d
        val inReach = best < reachPx
        val motion = home.motion(block)
        if (inReach) {
            blockedSpot = -1
            val near = best / reachPx
            val pull = 1f - near * near
            motion.follow(fx + (targets[nearest].centerX() - cx) * pull, fy + (targets[nearest].centerY() - cy) * pull)
        } else {
            motion.follow(fx, fy)
            val onBlocked = if (nearestBlocked >= 0 && bestBlocked < reachPx) nearestBlocked else -1
            if (onBlocked != blockedSpot) {
                if (onBlocked >= 0) feel(Haptic.No, BLOCKED_HAPTIC_STRENGTH)
                blockedSpot = onBlocked
            }
        }
        outlines.dots.focus(cx, cy)
        val reach = if (inReach) nearest else -1
        if (reach != snapped) {
            if (inReach) feel(Haptic.Step)
            snapped = reach
            outlines.dots.snap(reach)
        }
        val anchor = spots[nearest]
        home.makeRoom(anchor)
        if (hit?.anchor != anchor) hit = hit?.copy(anchor = anchor)
        focus()
    }

    /** Let go: the block goes to the nearest spot (gliding there from where it was dropped). */
    private fun drop() {
        val block = lifted ?: return
        lifted = null
        blockedSpot = -1
        outlines.dots.hide()
        val motion = home.motion(block)
        motion.lift(false)
        motion.follow(0f, 0f)
        feel(Haptic.Land)
        val anchor = hit?.anchor
        val stays = anchor == home.anchorOf(block) && !liftedAside
        if (anchor != null && !stays) {
            home.blockOrder.first(block, home.isMusicMode)
            when {
                home.isMusicMode -> home.moveMusicBlock(block, anchor)
                block.isClock -> themes.update(themes.tokens.placedClock(home.isWide, anchor))
                block.isGroup -> groups.move(block.group, home.isWide, anchor)
            }
        }
        home.setLifted(null)
    }

    /** Drop whatever the finger was doing, without applying it. */
    private fun cancelGesture() {
        stopCoast()
        cue.hide()
        removeCallbacks(liftTimer)
        removeCallbacks(pieceLift)
        if (carrying != null) endCarry()
        removeCallbacks(singleTap)
        tapPending = null
        lifted?.let {
            lifted = null
            outlines.dots.hide()
            home.motion(it).lift(false)
            home.motion(it).follow(0f, 0f)
            home.setLifted(null)
        }
    }

    private val blockBounds = ArrayList<RectF>()

    private fun blockRects(): List<RectF> {
        val blocks = home.blocks
        while (blockBounds.size < blocks.size) blockBounds += RectF()
        while (blockBounds.size > blocks.size) blockBounds.removeAt(blockBounds.lastIndex)
        for (i in blocks.indices) home.bounds(blocks[i], blockBounds[i])
        return blockBounds
    }

    // ------------------------------------------------------------------ inside the clock

    private fun pieceAt(h: Hit) = themes.tokens.clock.lines.getOrNull(h.line)?.getOrNull(h.index)

    /** Double-tapped the clock: its pieces become the things to touch; everything else fades back. */
    private fun enterClock() {
        lostClock.remember(themes.tokens.clock)
        inside = true
        home.dim(true, except = Block.Clock)
        refreshInside()
        hit = Hit(Zone.Piece, Block.Clock)
        focus()
        postDelayed(linger, LINGER_MILLIS * 2)
    }

    private fun exitClock() {
        if (!inside) return
        inside = false
        pieceEditor.finish()
        home.dim(false)
        tray = emptyList()
        outlines.setTray(tray)
        outlines.setCaret(null)
        outlines.setInside(null, pieceRects, 0, -1)
    }

    /** Where each piece is on screen, and the tray of fields the clock doesn't show yet. */
    private fun refreshInside() {
        val clock = home.clockView
        val n = minOf(clock.pieceCount, MAX_PIECES)
        for (k in 0 until n) {
            clock.pieceBounds(k, pieceRects[k])
            home.fromClock(pieceRects[k])
        }
        val h = hit
        val active = if (h != null && h.line >= 0) (0 until n).firstOrNull { clock.lineOfPiece(it) == h.line && clock.indexOfPiece(it) == h.index } ?: -1 else -1
        outlines.setInside(Block.Clock, pieceRects, n, active)
        layoutTray()
    }

    /** The missing fields in one wrapping row beside the clock, on the side facing the middle of the screen. */
    private fun layoutTray() {
        val t = themes.tokens
        val now = LocalDateTime.now()
        val is24 = DateFormat.is24HourFormat(context)
        val locale = resources.configuration.locales[0]
        val paint = outlines.trayText
        val items = t.clock.missing().map { f ->
            OutlineView.TrayItem(f, when (f) {
                Field.Text -> TEXT_PLACEHOLDER
                Field.Weather -> WEATHER_PLACEHOLDER
                else -> ClockText.piece(Piece(f), now, is24, locale).ifEmpty { "am/pm" }
            })
        }
        home.bounds(Block.Clock, rect)
        val pad = TRAY_PAD * d
        val gap = TRAY_GAP * d
        val edge = Globals.Space.EDGE * d
        val h = paint.textSize + pad * 2
        // first pass: row widths, to know how tall the tray is
        var x = edge
        var lines = 1
        for (item in items) {
            val w = paint.measureText(item.text) + pad * 4
            if (x + w > width - edge && x > edge) {
                lines++
                x = edge
            }
            x += w + gap
        }
        val below = t.clockAt(home.isWide).row < 2
        val trayH = lines * h + (lines - 1) * gap
        var y = if (below) rect.bottom + TRAY_OFFSET * d else rect.top - TRAY_OFFSET * d - trayH
        y = y.coerceIn(edge, (height - edge - trayH).coerceAtLeast(edge))
        x = edge
        for (item in items) {
            val w = paint.measureText(item.text) + pad * 4
            if (x + w > width - edge && x > edge) {
                x = edge
                y += h + gap
            }
            item.rect.set(x, y, x + w, y + h)
            x += w + gap
        }
        tray = items
        outlines.setTray(items)
    }

    private fun downInside(x: Float, y: Float) {
        downX = x
        downY = y
        lastX = x
        lastY = y
        glideX = 0f
        glideY = 0f
        velX = 0f
        velY = 0f
        dragging = false
        pinchSpan = 0f
        exitOnTap = false
        start = themes.tokens
        dismissWhisper()
        tray.firstOrNull { it.rect.contains(x, y) }?.let { item ->
            hit = Hit(Zone.Piece, Block.Clock)
            startCarry(Piece(item.field, text = if (item.field == Field.Text) TEXT_PLACEHOLDER else ""), item.text, -1, -1, x, y)
            return
        }
        home.bounds(Block.Clock, rect)
        val reach = Globals.Space.TOUCH_EDGE * d
        rect.inset(-reach, -reach)
        if (!rect.contains(x, y)) {
            hit = null
            exitOnTap = true
            return
        }
        home.toClock(x, y, local)
        val clock = home.clockView
        val j = clock.gapAt(local.x, local.y)
        val k = if (j >= 0) j else clock.pieceAt(local.x, local.y)
        if (k < 0) {
            hit = null
            return
        }
        hit = Hit(if (j >= 0) Zone.Gap else Zone.Piece, Block.Clock, line = clock.lineOfPiece(k), index = clock.indexOfPiece(k))
        if (j < 0) postDelayed(pieceLift, Globals.Motion.LIFT_DELAY)
        refreshInside()
        focus()
    }

    /** Held a piece: it comes off the clock and follows the finger. */
    private fun liftPiece() {
        val h = hit ?: return
        val p = pieceAt(h) ?: return
        val k = (0 until home.clockView.pieceCount).firstOrNull { home.clockView.lineOfPiece(it) == h.line && home.clockView.indexOfPiece(it) == h.index } ?: return
        feel(Haptic.Lift)
        val sky = if (p.field == Field.Weather) app.weather.at(p.text) else null
        val text = ClockText.piece(p, LocalDateTime.now(), DateFormat.is24HourFormat(context), resources.configuration.locales[0], sky)
        startCarry(p, text.ifEmpty { p.field.name }, h.line, h.index, downX, downY)
        pieceRects[k].setEmpty()
    }

    private fun startCarry(p: Piece, text: String, line: Int, index: Int, x: Float, y: Float) {
        carrying = p
        carryText = text
        carryLine = line
        carryIndex = index
        parent.requestDisallowInterceptTouchEvent(true)
        moveCarry(x, y)
    }

    /** The carried piece follows the finger; a caret shows where it would land, or nothing if it would be removed. */
    private fun moveCarry(x: Float, y: Float) {
        outlines.setGhost(carryText, x, y)
        home.bounds(Block.Clock, rect)
        val reach = DROP_REACH * d
        rect.inset(-reach, -reach)
        carryRemoves = !rect.contains(x, y)
        if (carryRemoves) {
            outlines.setCaret(null)
            return
        }
        home.toClock(x, y, local)
        home.clockView.slotAt(local.x, local.y, slot)
        val full = slot.newLine && themes.tokens.clock.lines.size >= ClockSpec.MAX_LINES && !(carryLine >= 0 && themes.tokens.clock.lines[carryLine].size == 1)
        if (full) {
            outlines.setCaret(null)
            return
        }
        caret.set(slot.caret)
        home.fromClock(caret)
        outlines.setCaret(caret)
    }

    /** Let go: into the slot, or (carried off the clock) removed; a fresh text piece opens for typing, and the weather asks for its city. */
    private fun dropCarry() {
        val p = carrying ?: return
        val spec = themes.tokens.clock
        val next = when {
            carryRemoves -> if (carryLine >= 0) spec.remove(carryLine, carryIndex) else spec
            carryLine >= 0 -> spec.move(carryLine, carryIndex, slot.line, slot.index, slot.newLine)
            else -> spec.insert(p, slot.line, slot.index, slot.newLine)
        }
        endCarry()
        if (next == spec) return
        feel(Haptic.Step)
        themes.update(themes.tokens.copy(clock = next))
        if (next.lines.isEmpty()) exitClock() // nothing left in there to edit: its ghost waits outside
        if (carryLine < 0 && !carryRemoves && (p.field == Field.Text || p.field == Field.Weather)) {
            val line = if (slot.newLine) slot.line else slot.line.coerceAtMost(next.lines.lastIndex)
            val index = if (slot.newLine) 0 else slot.index
            post { openPieceText(Hit(Zone.Piece, Block.Clock, line = line, index = index)) }
        }
    }

    private fun endCarry() {
        carrying = null
        outlines.setGhost(null, 0f, 0f)
        outlines.setCaret(null)
        post { if (inside) refreshInside() }
    }

    /** The group whose name (or, unnamed, the hint where it would go) is under ([x], [y]), or −1. */
    private fun nameAt(x: Float, y: Float): Int {
        val slop = Globals.Space.TOUCH_EDGE * d / 2
        for (g in 0 until home.groupCount) {
            if (!home.nameBounds(g, rect)) continue
            rect.inset(-slop, -slop)
            if (rect.contains(x, y)) return g
        }
        return -1
    }

    /** A group is named right where its name goes, home showing it as it's typed. */
    private fun openName(group: Int) {
        if (!home.nameBounds(group, rect)) return
        editingName = group
        pieceEditor.open(home.nameOf(group), rect)
    }

    /** A text piece is typed right where it sits. */
    /** Whether tapping the piece at [h] types in it: a text piece, and the weather while its city isn't known or after its last form. */
    private fun isTyped(h: Hit): Boolean {
        val p = pieceAt(h) ?: return false
        return p.field == Field.Text || p.field == Field.Weather && (isLastForm(p) || app.weather.at(p.text) == null)
    }

    private fun isLastForm(p: Piece) = p.form == ClockText.forms(p.field) - 1

    private fun openPieceText(h: Hit) {
        val p = pieceAt(h) ?: return
        val k = (0 until home.clockView.pieceCount).firstOrNull { home.clockView.lineOfPiece(it) == h.line && home.clockView.indexOfPiece(it) == h.index } ?: return
        editingText = h
        home.clockView.pieceBounds(k, rect)
        home.fromClock(rect)
        if (p.field == Field.Weather) pieceEditor.open(p.text.ifEmpty { app.weather.city }, rect, ask = "City")
        else pieceEditor.open(p.text, rect)
    }

    private fun onPieceText(text: String) {
        if (editingName >= 0) {
            groups.rename(editingName, text)
            return
        }
        val h = editingText ?: return
        if (pieceAt(h)?.field == Field.Weather) return // the city counts once it is all there
        themes.update(themes.tokens.copy(clock = themes.tokens.clock.update(h.line, h.index) { it.copy(text = text) }))
    }

    private fun closePieceText(text: String) {
        if (editingName >= 0) {
            groups.rename(editingName, text)
            editingName = -1
            post(::commit)
            return
        }
        val h = editingText ?: return
        editingText = null
        if (text.isNotBlank() && pieceAt(h)?.field == Field.Weather) onCity(h, text.trim())
        if (text.isBlank()) themes.update(themes.tokens.copy(clock = themes.tokens.clock.remove(h.line, h.index)))
        post(::commit)
    }

    private fun onCity(h: Hit, city: String) =
        themes.update(themes.tokens.copy(clock = themes.tokens.clock.update(h.line, h.index) { it.copy(text = city, form = if (isLastForm(it)) 0 else it.form) }))

    // ------------------------------------------------------------------ highlight, history

    private fun finishEdit() {
        keepLook()
        if (hit == null) return
        dragging = false
        if (gridding) outlines.dots.touch(false)
        post(::commit) // the change lands on the next frame; record it after that
        postDelayed(linger, LINGER_MILLIS)
        val t = themes.tokens
        if (!askedForPhoto && t.wallOn && t.wallFx.needsPhoto && app.wallpaper.bitmap == null) {
            askedForPhoto = true
            onNeedsPhoto()
        }
    }

    /** Asked once each time the editor opens: whoever says no can go on without. */
    private var askedForPhoto = false

    private fun snapshot(tokens: Tokens = themes.tokens, photo: String? = app.wallpaper.id) = StudioHistory.State(tokens, groups.all, home.musicAnchors.state, home.blockOrder.state, photo)

    /** Record the current look and groups as a step in history, and keep them. */
    private fun commit() {
        if (history?.commit(snapshot()) == true) {
            themes.save()
            if (home.isMusicMode && app.musicLook.hasArt) app.musicLook.syncWallpaperNow()
        }
        syncHistory()
    }

    /** Point the highlight at [hit]. */
    private fun focus() {
        outlines.highlight(hit ?: return)
    }

    private fun endFocus() {
        hit = null
        outlines.highlight(null)
    }

    /** The whisper sits where home is emptiest, lined up with that spot, so it never covers what it talks about. */
    private fun placeWhisper() {
        val at = home.clearestAnchor()
        home.anchorPoint(at, whisperAt)
        whisper.gravity = when (at.column) {
            0 -> Gravity.START
            1 -> Gravity.CENTER_HORIZONTAL
            else -> Gravity.END
        }
        val lp = whisper.layoutParams as LayoutParams
        lp.topMargin = (whisperAt.y - whisper.height / 2f).toInt().coerceIn(0, (height - whisper.height).coerceAtLeast(0))
        whisper.layoutParams = lp
    }

    private fun dismissWhisper() {
        if (whisperGone) return
        whisperGone = true
        whisperFade.animateTo(0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    /** Undo / redo: glide to a recorded state. */
    private fun step(target: StudioHistory.State?) {
        target ?: return
        groups.replaceAll(target.groups)
        target.musicAnchors?.let(home::restoreMusicAnchors)
        target.order?.let(home::restoreOrder)
        target.photo?.let { app.wallpaperSync.wear(it, themes.derive(target.tokens)) }
        themes.morphTo(target.tokens, settings.spring(SettingsRegistry.THEME_MOTION))
        syncHistory()
    }

    /** Reset / surprise: glide to a new state and record it. */
    private fun jump(target: Tokens, photo: String? = app.wallpaper.id) {
        themes.morphTo(target, settings.spring(SettingsRegistry.THEME_MOTION))
        history?.commit(snapshot(target, photo))
        syncHistory()
    }

    private fun syncHistory() {
        undo.isEnabled = history?.canUndo == true
        redo.isEnabled = history?.canRedo == true
        grid.label = (history?.current?.tokens?.grid ?: themes.tokens.grid).label
    }

    // ------------------------------------------------------------------ setting the grid

    /**
     * The grid tool: home fades back and its dots show; tapped again, the next preset. While they show,
     * a glide on home adds dots or takes them away, sideways across and up or down down; a tap is done.
     */
    private fun nextGrid() {
        if (gridding) {
            val next = home.fitting(themes.tokens.grid.next)
            jump(themes.tokens.copy(grid = next))
            layDots(next)
            outlines.dots.change(dots, spotCount)
            return
        }
        exitClock()
        endFocus()
        gridding = true
        outlines.bare = true
        home.dim(true)
        layDots(themes.tokens.grid)
        home.box(homeBox)
        outlines.dots.show(dots, free, spotCount, homeBox.centerX(), homeBox.centerY(), homeBox)
        outlines.dots.touch(false)
    }

    /** Where the dots of [grid] are now, every one free. */
    private fun layDots(grid: Grid) {
        val g = home.grid(grid)
        spotCount = 0
        for (j in 0 until g.down) for (i in 0 until g.across) {
            home.anchorPoint(g.at(i, j), dots[spotCount])
            free[spotCount++] = true
        }
    }

    private fun downOnGrid(x: Float, y: Float) {
        downX = x
        downY = y
        dragging = false
        pinchSpan = 0f
        start = themes.tokens
        hit = Hit(Zone.Grid)
        outlines.dots.focus(x, y)
        outlines.dots.touch(true)
    }

    /** The finger glides over the grid: the dots follow the count, as many as fit this screen. */
    private fun glideGrid(h: Hit, x: Float, y: Float) {
        outlines.dots.focus(x, y)
        if (home.isWide) {
            // The screen is on its side, and so is the grid: across is what the saved grid calls down.
            val dx = drag.dx
            drag.dx = drag.dy
            drag.dy = dx
        }
        val next = h.zone.drag(drag, start, h).let { it.copy(grid = home.fitting(it.grid)) }
        if (next.grid == themes.tokens.grid) return
        feel(Haptic.Step)
        themes.update(next)
        grid.label = next.grid.label
        layDots(next.grid)
        outlines.dots.change(dots, spotCount)
    }

    private fun endGrid() {
        if (!gridding) return
        gridding = false
        outlines.bare = false
        hit = null
        outlines.dots.hide()
        home.dim(false)
        commit()
    }

    /** The designs tool: open or fold the floating swatch strip beside it. */
    private fun toggleDesigns() {
        if (designTray.isOpen) {
            feel(Haptic.Close)
            designTray.show(false)
            return
        }
        feel(Haptic.Open)
        syncDesigns()
        puck.toolBounds(designs, designAnchor)
        designTray.show(true, designAnchor, puck.isOnRight)
    }

    private fun saveDesign() {
        val look = themes.own()
        savedDesigns.save(SavedDesign(look, groups.all, if (look.wallOn) app.wallpaper.keep() else null))
        syncDesigns()
    }

    private fun pickDesign(target: SavedDesign) {
        target.groups?.let(groups::replaceAll)
        app.wallpaper.keep() // so undo can bring it back
        val look = app.musicLook.dress(target.tokens)
        target.photo?.let { app.wallpaperSync.wear(it, themes.derive(look)) }
        jump(look, target.photo ?: app.wallpaper.id)
        designTray.setDesigns(savedDesigns.all, savedDesigns.indexOf(target.tokens, groups.all, target.photo))
    }

    private fun holdDesign(index: Int, tile: View) = onMenu(
        listOf(
            MenuOption(Icons.share, "Share") { shareDesign(index, tile) },
            MenuOption(Icons.trash, "Remove") { if (savedDesigns.remove(index)) syncDesigns() },
        ), tile,
    )

    /** The design as one file, handed to whatever app the user picks. */
    private fun shareDesign(index: Int, tile: View) {
        val design = savedDesigns.all.getOrNull(index) ?: return
        app.background.execute {
            val photo = design.photo?.let(app.wallpaper::kept)?.takeIf { it.exists() }?.readBytes()
            val file = KeptFiles.write(app, DesignFile.NAME, DesignFile.write(design, photo))
            app.main.post { Share.content(DesignFile.MIME) { file }.send(context, tile) }
        }
    }

    private fun smallPhoto(name: String, found: (Bitmap) -> Unit) = app.background.execute {
        val small = BitmapFactory.decodeFile(app.wallpaper.kept(name).path, BitmapFactory.Options().apply { inSampleSize = SMALL_PHOTO })
        if (small != null) app.main.post { found(small) }
    }

    private fun syncDesigns() {
        designTray.setDesigns(savedDesigns.all, savedDesigns.indexOf(themes.own(), groups.all, app.wallpaper.id))
    }

    override fun applyTheme(theme: Theme) {
        outlines.applyTheme(theme)
        cue.applyTheme(theme)
        whisper.style(theme, Globals.Type.WHISPER, theme.muted)
        theme.dp(Globals.Space.EDGE).toInt().let { whisper.setPadding(it, 0, it, 0) }
        puck.applyTheme(theme)
        designTray.applyTheme(theme)
        pieceEditor.applyTheme(theme)
        lostClock.applyTheme(theme)
        lostClock.place(isOpen && !inside)
        if (inside) refreshInside()
    }

    private companion object {
        const val MAX_SPOTS = GridDots.MOST

        /** A design's tile shows its photo this many times smaller. */
        const val SMALL_PHOTO = 8
        const val ACROSS = 0
        const val ALONG = 1
        const val HALF = 0.5f
        const val TOUCH_GAIN = 1.4f // fingers travel less than a mouse; Token Studio's gains are per pointer px

        /**
         * A value glide's gain by finger speed (dp/ms): one at [NATURAL_SPEED], down to [PRECISE_GAIN]
         * slower, up to [FAST_GAIN] faster. Speed is smoothed over moves by [SPEED_SMOOTHING].
         */
        const val NATURAL_SPEED = 0.5f
        const val PRECISE_GAIN = 0.4f
        const val FAST_GAIN = 5f
        const val SPEED_SMOOTHING = 0.35f

        /** A glide let go slower than this (dp/ms), or held still this long first (ms), doesn't coast. */
        const val COAST_MIN_SPEED = 0.3f
        const val STILL_MILLIS = 60L

        /** How far a coast carries on: as far as its speed would go in this long (ms). */
        const val COAST_MILLIS = 220f
        const val COAST_PRECISION = 0.5f
        const val MILLIS_PER_SECOND = 1000f

        /** Finger travel per step of an icon grid's spacing. */
        const val SPREAD_STEP_DP = 14f
        const val LINGER_MILLIS = 1100L

        const val MAX_PIECES = 32
        const val TEXT_PLACEHOLDER = "text"
        const val WEATHER_PLACEHOLDER = "weather"
        const val TRAY_PAD = 6f
        const val TRAY_GAP = 8f
        const val TRAY_OFFSET = 20f
        /** How far outside the clock a carried piece still lands on it; further out removes it. */
        const val DROP_REACH = 48f
        const val PRECISION = 0.001f
        const val WHISPER_RISE = 8f
        const val BLOCKED_HAPTIC_STRENGTH = 0.55f
    }
}
