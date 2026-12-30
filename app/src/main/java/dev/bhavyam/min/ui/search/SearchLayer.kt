package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchEngine
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Backdrop
import dev.bhavyam.min.ui.common.Defocus
import dev.bhavyam.min.ui.common.ImeDriver
import dev.bhavyam.min.ui.common.Themed
import java.util.concurrent.Executor
import kotlin.math.abs

/**
 * Search, over home. Pulling down blurs and gently recedes home directly under the finger without
 * waking the keyboard; releasing past the commit point (or flicking down) finishes the blur while
 * bringing up the keyboard and the search bar together on a critically damped spring. Pushing back
 * up mirrors it: the finger eases home back into focus, and releasing drops the keyboard and
 * search bar together.
 *
 * Tapping a result (or Enter) does it. The top hit's ways are always open beneath it with the usual
 * one picked; any other result that can be done several ways — a person on calls, texts or
 * WhatsApp — opens its ways on the first tap, and the second tap does the picked one.
 */
@SuppressLint("ViewConstructor")
class SearchLayer(
    context: Context,
    private val settings: SettingsStore,
    private val engine: SearchEngine,
    private val searchExecutor: Executor,
    backdrop: Backdrop,
    private val host: Host,
) : FrameLayout(context), Themed, ResultList.Listener, ResultList.State {

    interface Host {
        /** Do [action] of [item] (search has already learned from it). */
        fun run(item: SearchItem, action: ItemAction, source: View?)

        /** Holding [item] runs [stay] (its menu), and moving on from there carries it onto home. */
        fun pickUp(item: SearchItem, source: View, stay: () -> Unit)

        /** Whether there is an AI to talk to; starts a conversation with [text], out of [bar]. */
        val canChat: Boolean
        fun chat(text: String, bar: View)

        /** What [item] offers when held, coming out of [anchor]; false if that is nothing. */
        fun showMenu(item: SearchItem, anchor: View): Boolean
    }

    private val results = ResultList(context, settings, this)
    private val bar = SearchField(context, settings, onChange = { queryChanged() }, onEnter = ::enter, onPick = ::picked, onSend = ::send)
    private val offers = OfferBar(context, settings, onOffer = { item, view -> run(item, 0, view) })
    private val paste = PasteChip(context, settings) { setQuery(it.toString(), select = false) }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(results, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(offers, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(paste, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(bar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private val backdrop = backdrop.claim()
    private val scrim = ColorDrawable()
    private val melt = Defocus(content, Globals.Motion.RECEDE_BLUR * resources.displayMetrics.density)
    private var given = 0f

    /** Home blur and scrim, 0 sharp … 1 blurred behind search (tracks finger on pull-down and push-up). */
    private val blur = Spring(PRECISION) { blurMoved() }.also { it.onRest = ::settled }

    /** The keyboard, 0 down … 1 up (only engages on release, never during a pull from home). */
    private val keys = Spring(PRECISION) { keysMoved() }.also { it.onRest = ::settled }

    /** The search bar and results, 0 gone … 1 settled in place (rises and drops with the keyboard). */
    private val reveal = Spring(PRECISION) { revealMoved() }.also { it.onRest = ::settled }

    /** The keyboard rides [keys] once released. */
    private val keyboard = ImeDriver(this, ::keyboardRefused)

    /** Whether we have engaged the keyboard for the current session (false during an uncommitted pull). */
    private var keyboardEngaged = false

    /** The keyboard wouldn't be driven by hand: it moves on its own. */
    private var keyboardOnItsOwn = false

    /**
     * The keyboard's height (px, from the bottom edge) the last time it was up. Search is always laid
     * out for it, so nothing re-lays out while it moves.
     */
    private var keyboardHeight = 0
    private var barsBottom = 0

    /** 1 once the keyboard was put away on its own while search is open (its hide button), else 0. */
    private val keyboardAway = Spring(PRECISION) { place() }.also { it.onRest = { if (it.value == 0f) spread(false) } }

    /** Laid out over the keyboard's room too: from when it starts to go until it is all the way back. */
    private var isSpread = false

    private val pull get() = Globals.Motion.SEARCH_PULL * resources.displayMetrics.density
    private val rise get() = Globals.Motion.SEARCH_RISE * resources.displayMetrics.density

    /** Where search is headed (it may still be moving). */
    var isOpen = false
        private set

    val query: String get() = bar.input.text.toString()

    /** The item whose ways are open (the top hit's always are), and which of them is picked. */
    private var focused: SearchItem? = null
    override var selectedAction = 0
        private set

    /**
     * When nothing on the phone matched, the place to search that Enter sends the query to (an index
     * into the engine's offers), turned on the bar's glyph.
     */
    private var offerPicked = 0

    /** What the bar's glyph turns through, refilled in place. */
    private val glyphs = ArrayList<Icons.Icon>()

    /** While naming something: what Enter does with the name typed (search runs no query meanwhile). */
    private var naming: ((String) -> Unit)? = null

    private var lastQuery = ""
    private var lastQueryAt = 0L
    private var lastTopId: String? = null

    /** Latest immutable snapshot rendered on screen. */
    private var snapshot: SearchEngine.Snapshot = engine.currentSnapshot()
    private var searchTicket = 0
    private var displayedTicket = 0
    /** True once all sources (not just fast apps/offers) have been rendered for [displayedTicket]. */
    private var displayedFull = true
    private var lastTypedAt = 0L
    /** Deferred full-source pass for 1–3 letter queries once the user pauses typing. */
    private val dispatchFullSearch = Runnable { runSearch(fastOnly = false) }

    private enum class Drag { UNDECIDED, DISMISS, NONE }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var drag = Drag.NONE
    private var downY = 0f
    private var downX = 0f
    private var velocity: VelocityTracker? = null

    /** Whether the pull from home or push-up from search has crossed its commit detent (felt as a tick). */
    private var pastCommit = false

    init {
        visibility = INVISIBLE
        background = scrim
        content.alpha = 0f
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // The content sits above the keyboard and slides down into its space if the keyboard is put
        // away: it must stay visible there, not be cut off at the keyboard's edge.
        clipToPadding = false
        setOnApplyWindowInsetsListener { _, insets -> fitInsets(insets) }
    }

    /**
     * Pads for the bars and for the keyboard's full height, whether or not it is up right now — the
     * layout never changes as it moves. If the keyboard goes away on its own while search is open
     * (back, the keyboard's own hide button), search follows it down and the results take the whole screen.
     */
    private fun fitInsets(insets: WindowInsets): WindowInsets {
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        barsBottom = bars.bottom
        val imeUp = insets.isVisible(WindowInsets.Type.ime())
        val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
        if (imeUp && ime > bars.bottom) keyboardHeight = ime
        setPadding(bars.left, bars.top, bars.right, if (isSpread) bars.bottom else maxOf(bars.bottom, keyboardHeight))
        if (isOpen && !keys.isRunning && !reveal.isRunning && !blur.isRunning && !keyboard.isDriving) {
            if (!imeUp) spread(true)
            keyboardAway.animateTo(if (imeUp) 0f else 1f, settings.spring(SettingsRegistry.SEARCH_MOTION))
        }
        return WindowInsets.CONSUMED
    }

    /** Takes the keyboard's room for the results, or gives it back. What is on screen stays where it is: [place] makes up for it. */
    private fun spread(on: Boolean) {
        if (isSpread == on) return
        isSpread = on
        setPadding(paddingLeft, paddingTop, paddingRight, if (on) barsBottom else maxOf(barsBottom, keyboardHeight))
        place()
    }

    /** The keyboard wouldn't be moved by hand: show or hide it now, the usual way. */
    private fun keyboardRefused() {
        keyboardOnItsOwn = true
        imeTo(isOpen)
    }

    /**
     * Show or hide the keyboard the usual way. Android refuses while it is still cancelling an
     * earlier keyboard animation; then it is asked again on the next frame (for whatever search wants
     * by then), and if it refuses again the keyboard is left where it is.
     */
    private fun imeTo(shown: Boolean, retry: Boolean = true) {
        val controller = bar.input.windowInsetsController ?: return
        try {
            if (shown) controller.show(WindowInsets.Type.ime()) else controller.hide(WindowInsets.Type.ime())
        } catch (_: IllegalStateException) {
            if (retry) post { imeTo(isOpen, retry = false) }
        }
    }

    // ---------------------------------------------------------------- results

    /**
     * Called on every keystroke inside `EditText.afterTextChanged`: returns immediately without
     * blocking the keyboard.
     *
     * Two-stage progressive search keeps typing smooth:
     *  - Empty query: cleared immediately in O(1) so stale results never linger.
     *  - 1–3 letters ([SHORT_QUERY_LENGTH]): fast sources (apps, calculator, offers) run at once so
     *    the top app appears immediately; broad catalogs (people, settings, shortcuts, messages,
     *    files…) wait [SHORT_FULL_DELAY_MS] so fast typing doesn't thrash 20+ rows on every letter.
     *  - 4+ letters: the query is already specific enough that few items match, so all sources run
     *    immediately off the main thread.
     */
    private fun queryChanged() {
        lastTypedAt = SystemClock.uptimeMillis()
        searchTicket++
        removeCallbacks(dispatchFullSearch)
        val raw = bar.input.text
        if (raw.isBlank() || naming != null) {
            bar.input.setCompletion("", animate = false)
            // Clearing the field is O(1): empty immediately so stale results never linger over an empty box.
            displayedTicket = searchTicket
            displayedFull = true
            applySnapshot(SearchEngine.Snapshot.EMPTY)
            // Then what is pinned, found again off the main thread.
            if (naming == null) runSearch(fastOnly = false)
            return
        }
        val short = raw.trim().length <= SHORT_QUERY_LENGTH
        if (short) {
            runSearch(fastOnly = true)
            postDelayed(dispatchFullSearch, SHORT_FULL_DELAY_MS)
        } else {
            runSearch(fastOnly = false)
        }
    }

    private fun runSearch(fastOnly: Boolean) {
        val ticket = searchTicket
        val raw = bar.input.text.toString()
        searchExecutor.execute {
            val snap = engine.searchSnapshot(raw, fastOnly)
            post {
                if (ticket != searchTicket) return@post
                displayedTicket = ticket
                displayedFull = !fastOnly
                applySnapshot(snap)
            }
        }
    }

    /** Ensure [snapshot] has full results for the current input (e.g. when Enter is pressed mid-burst). */
    private fun flushSearch() {
        if (displayedTicket == searchTicket && displayedFull) return
        removeCallbacks(dispatchFullSearch)
        val ticket = searchTicket
        displayedTicket = ticket
        displayedFull = true
        applySnapshot(engine.searchSnapshot(bar.input.text.toString(), fastOnly = false))
    }

    private fun applySnapshot(snap: SearchEngine.Snapshot) {
        val queryChanged = snap.query.normalized != snapshot.query.normalized
        snapshot = snap
        val top = snap.top
        if (queryChanged) {
            focused = top?.takeIf { it.actions.size > 1 }
            selectedAction = top?.let(engine::defaultAction) ?: 0
            offerPicked = 0
        }
        renderSnapshot()
    }

    /**
     * Draw what the engine holds now (called when a background source updated underneath the
     * query). The copy is taken on the search thread: the engine is locked while it searches, and
     * the screen never waits for that.
     */
    fun showResults() {
        if (visibility != VISIBLE || !isOpen || displayedTicket != searchTicket || !displayedFull) return
        // If the user just pressed a key, defer background-source refreshes so they don't collide with typing.
        if (SystemClock.uptimeMillis() - lastTypedAt < SHORT_FULL_DELAY_MS) {
            removeCallbacks(dispatchFullSearch)
            postDelayed(dispatchFullSearch, SHORT_FULL_DELAY_MS)
            return
        }
        showLater { engine.currentSnapshot() }
    }

    /** [make] runs on the search thread; what it makes is drawn unless the query changed meanwhile. */
    private fun showLater(make: () -> SearchEngine.Snapshot) {
        val ticket = searchTicket
        searchExecutor.execute {
            val snap = make()
            post { if (ticket == searchTicket) applySnapshot(snap) }
        }
    }

    private fun renderSnapshot() {
        val snap = snapshot
        val shown = visibility == VISIBLE && isOpen && reveal.value > 0.2f
        val top = snap.top
        val topId = top?.id
        val topChanged = shown && topId != lastTopId
        lastTopId = topId
        if (offerPicked >= snap.offers.size) offerPicked = 0
        focused?.let { f ->
            if (selectedAction !in f.actions.indices) selectedAction = engine.defaultAction(f).coerceIn(0, maxOf(0, f.actions.size - 1))
        }
        results.show(snap, this, animate = shown)
        val typed = bar.input.text
        offers.show(snap.offers, typed.isNotEmpty())
        paste.show(free = typed.isEmpty() && naming == null)
        offers.light(if (nothingFound()) offerPicked else -1)
        val name = top?.title?.takeIf {
            settings[SettingsRegistry.COMPLETE] && typed.isNotEmpty() && it.length > typed.length && it.regionMatches(0, typed.toString(), 0, typed.length, ignoreCase = true)
        }
        bar.input.setCompletion(name?.substring(typed.length).orEmpty(), animate = shown)
        bar.input.setVerb(
            when {
                typed.isEmpty() || naming != null || top == null -> ""
                nothingFound() -> snap.offers.getOrNull(offerPicked)?.shortTitle.orEmpty()
                top.level != null || top.checklist != null -> "" // done right in its row
                else -> top.actions.getOrNull(if (top === focused) selectedAction else engine.defaultAction(top))?.label.orEmpty()
            },
        )
        glyphs.clear()
        val pick = when {
            naming != null -> 0.also { glyphs += Icons.check }
            top == null -> 0.also { glyphs += Icons.search }
            nothingFound() -> offerPicked.coerceIn(0, maxOf(0, snap.offers.size - 1)).also {
                snap.offers.forEach { offer -> offer.actions.firstOrNull()?.let { glyphs += it.glyph } }
            }
            else -> {
                top.actions.forEach { glyphs += it.glyph }
                val chosen = if (top === focused) selectedAction else engine.defaultAction(top)
                chosen.coerceIn(0, maxOf(0, top.actions.size - 1))
            }
        }
        bar.showGlyphs(glyphs, pick, animate = shown)
        bar.showSend(typed.isNotEmpty() && host.canChat && naming == null, animate = shown)
        if (topChanged && top != null && !nothingFound()) bar.pulseTopHit()
    }

    /** The send button: what was typed starts a conversation with the AI. */
    private fun send() {
        val text = query.trim()
        if (text.isEmpty()) return
        feel(Haptic.Do)
        host.chat(text, bar)
    }

    /** Nothing on the phone matched: the top hit is the first place to search instead. */
    private fun nothingFound() = snapshot.top != null && snapshot.top in snapshot.offers

    /** The bar's glyph was turned to [i]: the top hit's way, or the place to search, that Enter will use. */
    private fun picked(i: Int) {
        val top = snapshot.top ?: return
        if (nothingFound()) {
            offerPicked = i.coerceIn(0, maxOf(0, snapshot.offers.size - 1))
            offers.light(offerPicked)
            return
        }
        focused = top
        selectedAction = i.coerceIn(0, maxOf(0, top.actions.size - 1))
        results.show(snapshot, this, animate = true)
    }

    override fun verbOf(item: SearchItem): String? {
        if (item.actions.size < 2) return null
        val i = (if (item === focused) selectedAction else engine.defaultAction(item)).coerceIn(0, item.actions.lastIndex)
        return item.actions[i].label
    }

    override fun isFocused(item: SearchItem) = item === focused

    override val typed: String get() = snapshot.query.normalized

    private fun enter() {
        naming?.let { done ->
            bar.pulseEnter()
            feel(Haptic.Do)
            val name = query.trim()
            done(name)
            // Named: search shows it found by its new name at once. Unnamed: nothing to show.
            if (name.isEmpty()) close() else {
                stopNaming()
                setQuery(name, select = false, silent = true)
            }
            return
        }
        flushSearch()
        val top = snapshot.top
        if (top == null) {
            if (query.isNotBlank()) {
                bar.pulseEnter()
                feel(Haptic.No)
            }
            return
        }
        bar.pulseEnter()
        if (nothingFound()) {
            val offer = snapshot.offers.getOrNull(offerPicked) ?: return
            offers.pulseLit()
            run(offer, 0, bar)
        } else {
            activate(top, results.topHitRow)
        }
    }

    /** One way, or ways already open: do it. Otherwise the first tap opens its ways. */
    private fun activate(item: SearchItem, source: View?) {
        if (item.actions.isEmpty()) return
        when {
            item.actions.size == 1 -> run(item, 0, source)
            focused === item -> run(item, selectedAction.coerceIn(0, item.actions.lastIndex), source)
            else -> {
                feel(Haptic.Step)
                focused = item
                selectedAction = engine.defaultAction(item).coerceIn(0, item.actions.lastIndex)
                renderSnapshot()
            }
        }
    }

    private fun run(item: SearchItem, action: Int, source: View?) {
        val act = item.actions.getOrNull(action) ?: return
        rememberQuery()
        feel(Haptic.Do)
        engine.chose(item, act)
        host.run(item, act, source)
    }

    override fun tapped(item: SearchItem, view: View) = activate(item, view)

    override fun tappedAction(row: ResultRow, action: Int) {
        val item = row.item ?: return
        if (action !in item.actions.indices) return
        selectedAction = action
        run(item, action, row)
    }

    /**
     * Held: what it offers comes out of it, and moving on carries it onto home. A result with
     * nothing to offer but several ways opens those.
     */
    override fun longPressed(item: SearchItem, view: View): Boolean {
        host.pickUp(item, view) {
            if (!host.showMenu(item, view) && item.actions.size >= 2) focusWays(item)
        }
        return true
    }

    private fun focusWays(item: SearchItem) {
        focused = item
        selectedAction = engine.defaultAction(item).coerceIn(0, item.actions.lastIndex)
        renderSnapshot()
    }

    override fun expand(category: Category) = showLater {
        engine.expand(category)
        engine.currentSnapshot()
    }

    override fun tappedOutside() = close()

    private fun rememberQuery() {
        lastQuery = query.trim()
        lastQueryAt = SystemClock.elapsedRealtime()
    }

    // ---------------------------------------------------------------- open / close

    /**
     * Follow a pull from home: [distance] px dragged down since the gesture began.
     * Only home's blur and scrim follow the finger; the keyboard and search bar wait for release.
     */
    fun dragOpen(distance: Float) {
        if (visibility != VISIBLE) {
            visibility = VISIBLE
            content.alpha = 0f
            reveal.snapTo(0f)
        }
        val p = resisted(distance / pull)
        val past = p > Globals.Motion.COMMIT_FRACTION
        if (past != pastCommit) feel(if (past) Haptic.Arm else Haptic.Disarm)
        pastCommit = past
        blur.snapTo(p)
    }

    /** End a pull from home with vertical [velocity] (px/s, positive downwards). */
    fun releaseOpen(velocity: Float) {
        pastCommit = false
        val fling = Globals.Motion.FLING_VELOCITY * resources.displayMetrics.density
        val commit = velocity > fling || (velocity > -fling && blur.value > Globals.Motion.COMMIT_FRACTION)
        if (commit) {
            open(null, (velocity / pull).coerceAtLeast(0f))
        } else {
            blur.animateTo(0f, settings.spring(SettingsRegistry.SEARCH_MOTION), velocity / pull)
        }
    }

    /** Open, optionally typing [query] (else the last search, if recent, waits selected). */
    fun open(query: String?, velocity: Float = 0f) {
        val wasOpen = isOpen
        if (visibility != VISIBLE) visibility = VISIBLE
        if (!wasOpen) {
            feel(Haptic.Open)
            prepareQuery(query)
        } else if (query != null) {
            setQuery(query, select = false, silent = true)
        }
        isOpen = true
        keyboardAway.snapTo(0f)
        spread(false)
        val spec = settings.spring(SettingsRegistry.SEARCH_MOTION)
        blur.animateTo(1f, spec, velocity)
        reveal.animateTo(1f, spec, velocity)
        bar.input.requestFocus()
        if (!keyboardEngaged) {
            keyboardEngaged = true
            keyboardOnItsOwn = false
            keyboard.begin()
        }
        if (keyboardOnItsOwn) {
            imeTo(true)
            keys.snapTo(1f)
        } else {
            keyboard.begin()
            keys.animateTo(1f, spec, velocity)
        }
    }

    /**
     * Opens the bar to name something: [about] says what in the hint, [suggestion] waits selected to
     * be typed over. Enter hands the name to [done] (an empty one too: that takes a name away);
     * closing any other way names nothing.
     */
    fun name(about: String, suggestion: String, done: (String) -> Unit) {
        naming = done
        bar.input.hint = "Name for $about"
        if (isOpen) setQuery(suggestion, select = true, silent = true) else open(suggestion)
        bar.input.selectAll()
    }

    private fun stopNaming() {
        if (naming == null) return
        naming = null
        bar.input.hint = SearchField.HINT
        bar.input.setTextSilently("")
    }

    /** Close: blur clears and the keyboard and search bar drop together. */
    fun close(velocity: Float = 0f) {
        if (!isOpen && !blur.isRunning && !keys.isRunning && !reveal.isRunning && blur.value <= 0f && keys.value <= 0f && reveal.value <= 0f) return
        val wasOpen = isOpen
        if (wasOpen && query.isNotBlank() && naming == null) rememberQuery()
        if (wasOpen) feel(Haptic.Close)
        bar.calm()
        stopNaming()
        isOpen = false
        removeCallbacks(dispatchFullSearch)
        searchTicket++
        val spec = settings.spring(SettingsRegistry.SEARCH_MOTION)
        val v = minOf(velocity, 0f)
        blur.animateTo(0f, spec, v)
        reveal.animateTo(0f, spec, v)
        if (keyboardEngaged) {
            // Already put away (back, or its own hide button): moving it by hand would bring it up again first.
            if (keyboardAway.target == 1f) keyboardOnItsOwn = true
            if (keyboardOnItsOwn) {
                imeTo(false)
                keys.snapTo(0f)
            } else {
                keyboard.begin()
                keys.animateTo(0f, spec, v)
            }
        } else {
            keys.snapTo(0f)
        }
    }

    /** Back to a clean, closed state with no animation (the launcher went to the background). */
    fun reset() {
        bar.calm()
        offers.hideNow()
        paste.hideNow()
        stopNaming()
        isOpen = false
        removeCallbacks(dispatchFullSearch)
        searchTicket++
        keyboardEngaged = false
        keyboard.end(false)
        imeTo(false)
        bar.input.clearFocus()
        blur.snapTo(0f)
        reveal.snapTo(0f)
        keys.snapTo(0f)
        keyboardAway.snapTo(0f)
        spread(false)
        // Snapping settles nothing (no spring comes to rest), so put search away by hand: left
        // visible, its empty layer would still take every touch meant for home.
        visibility = INVISIBLE
    }

    /** Fill the field (given, remembered, or empty) and its results before the bar rises in. */
    private fun prepareQuery(query: String?) {
        lastTopId = null
        val recent = when (settings[SettingsRegistry.SEARCH_OPENS]) {
            SettingsRegistry.OPENS_LAST -> true
            SettingsRegistry.OPENS_RECENT -> SystemClock.elapsedRealtime() - lastQueryAt < Globals.Timing.REMEMBER_QUERY_MS
            else -> false
        }
        when {
            query != null -> setQuery(query, select = false, silent = true)
            recent && lastQuery.isNotEmpty() -> setQuery(lastQuery, select = true, silent = true)
            else -> setQuery("", select = false, silent = true)
        }
    }

    private fun setQuery(text: String, select: Boolean, silent: Boolean = false) {
        val input = bar.input
        if (input.text.toString() != text) {
            if (silent) input.setTextSilently(text) else input.setText(text)
        } else {
            queryChanged()
        }
        if (select) input.selectAll() else input.setSelection(input.length())
    }

    /** Once every motion has come to rest, hand the keyboard back where search ended up. */
    private fun settled() {
        if (blur.isRunning || keys.isRunning || reveal.isRunning) return
        if (keyboardEngaged && !keyboardOnItsOwn && !keyboard.end(isOpen)) keyboardRefused()
        if (!isOpen) {
            keyboardEngaged = false
            bar.input.clearFocus()
            if (blur.value <= 0f && keys.value <= 0f && reveal.value <= 0f) visibility = INVISIBLE
        }
    }

    /** Free between closed and open, rubber-banded past open. */
    private fun resisted(p: Float) =
        if (p <= 1f) p.coerceAtLeast(0f) else 1f + rubberBand(p - 1f, 1f, Globals.Motion.RUBBER_BAND)

    /** Blur spring moved: update home's blur/recession and the scrim. Allocates nothing. */
    private fun blurMoved() {
        val b = blur.value.coerceIn(0f, 1f)
        backdrop.set(b)
        scrim.alpha = (b * Globals.Alpha.BACKDROP_SCRIM * OPAQUE).toInt()
    }

    /** Keyboard spring moved: place the IME. Allocates nothing. */
    private fun keysMoved() {
        if (keyboardEngaged) keyboard.set(keys.value)
    }

    /** What is in front of search grows out of its bar ([p] 0 … 1): the bar and results melt away behind it. */
    fun giveWay(p: Float) {
        given = p
        melt.set(p)
        content.alpha = reveal.value.coerceIn(0f, 1f) * (1f - p)
    }

    /** What had grown out of the bar went back into it: typing goes on here. */
    fun takeBack() {
        bar.input.requestFocus()
        imeTo(true)
    }

    /** Reveal spring moved: fade, scale and lift the bar and results. Allocates nothing. */
    private fun revealMoved() {
        val r = reveal.value.coerceAtLeast(0f)
        content.alpha = minOf(r, 1f) * (1f - given)
        val scale = Globals.Motion.SEARCH_SCALE_FROM + (1f - Globals.Motion.SEARCH_SCALE_FROM) * r
        if (content.width > 0 && content.height > 0) {
            content.pivotX = content.width / 2f
            content.pivotY = content.height.toFloat()
        }
        content.scaleX = scale
        content.scaleY = scale
        place()
    }

    /** The content: risen into place as it arrives, above the keyboard, and down into its room as it is put away. */
    private fun place() {
        val r = reveal.value.coerceAtLeast(0f)
        val lift = (keyboardHeight - barsBottom).coerceAtLeast(0)
        content.translationY = (1f - r) * rise + (keyboardAway.value - if (isSpread) 1f else 0f) * lift
    }

    // ---------------------------------------------------------------- pushing it back up

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
                drag = Drag.UNDECIDED
            }
            MotionEvent.ACTION_MOVE -> if (drag == Drag.UNDECIDED) {
                velocity?.addMovement(e)
                decide(e)
            }
        }
        return drag == Drag.DISMISS
    }

    /**
     * Search came down with a pull, so it goes back with a push: a clear upward drag closes it once
     * the list is at its end (the best results, nearest the bar) — or anywhere on the bar itself.
     * Before that, an upward drag scrolls the list as usual. The push eases home's blur back down
     * with the finger (mirroring the pull); letting go past the detent drops the keyboard and bar together.
     */
    private fun decide(e: MotionEvent) {
        val dx = e.x - downX
        val dy = e.y - downY
        if (abs(dx) < touchSlop && abs(dy) < touchSlop) return
        val onBar = downY >= content.top + content.translationY + offers.top
        drag = if (-dy > abs(dx) && (onBar || !results.canScrollVertically(1))) Drag.DISMISS else Drag.NONE
        if (drag == Drag.DISMISS) {
            downY = e.y
            pastCommit = false
            blur.stop()
            reveal.stop()
            parent?.requestDisallowInterceptTouchEvent(true)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        velocity?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> when (drag) {
                Drag.UNDECIDED -> decide(e)
                Drag.DISMISS -> {
                    val p = (1f + (e.y - downY) / pull).coerceIn(0f, 1f)
                    val past = p < 1f - Globals.Motion.COMMIT_FRACTION
                    if (past != pastCommit) feel(if (past) Haptic.Arm else Haptic.Disarm)
                    pastCommit = past
                    blur.snapTo(p)
                    // Keep the bar gently present while pushing so the user sees home sharpening through it.
                    reveal.snapTo(DISMISS_REVEAL_FLOOR + (1f - DISMISS_REVEAL_FLOOR) * p)
                }
                Drag.NONE -> Unit
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tracker = velocity
                tracker?.computeCurrentVelocity(MILLIS_PER_SECOND)
                if (drag == Drag.DISMISS) {
                    val v = if (e.actionMasked == MotionEvent.ACTION_UP && tracker != null) tracker.yVelocity else 0f
                    val fling = Globals.Motion.FLING_VELOCITY * resources.displayMetrics.density
                    val dismiss = v < -fling || (v < fling && blur.value < 1f - Globals.Motion.COMMIT_FRACTION)
                    if (dismiss) close(v / pull) else open(null, (v / pull).coerceAtLeast(0f))
                }
                pastCommit = false
                drag = Drag.NONE
                tracker?.recycle()
                velocity = null
            }
        }
        return true
    }

    // ---------------------------------------------------------------- theme

    override fun applyTheme(theme: Theme) {
        results.applyTheme(theme)
        bar.applyTheme(theme)
        val m = resources.displayMetrics
        offers.applyTheme(theme, theme.tokens.appsAt(m.widthPixels > m.heightPixels).column)
        scrim.color = theme.bg
        scrim.alpha = (blur.value.coerceIn(0f, 1f) * Globals.Alpha.BACKDROP_SCRIM * OPAQUE).toInt()
        val edge = theme.dp(Globals.Space.EDGE).toInt()
        val fieldGap = theme.dp(Globals.Space.FIELD_BOTTOM).toInt()
        (bar.layoutParams as MarginLayoutParams).setMargins(edge, fieldGap, edge, fieldGap)
        paste.applyTheme(theme)
        (paste.layoutParams as MarginLayoutParams).setMargins(edge, fieldGap, edge, 0)
        (offers.layoutParams as MarginLayoutParams).setMargins(edge, fieldGap, edge, 0)
        bar.requestLayout()
        if (visibility == VISIBLE && isOpen) showResults()
    }

    private companion object {
        const val PRECISION = 0.001f
        const val MILLIS_PER_SECOND = 1000
        const val OPAQUE = 255
        /** Minimum reveal while actively pushing up, before release commits dismissal. */
        const val DISMISS_REVEAL_FLOOR = 0.35f
        /**
         * Queries up to this many characters match hundreds of broad-catalog rows (contacts,
         * shortcuts, messages, settings, files), so only fast sources run immediately and broad
         * sources wait [SHORT_FULL_DELAY_MS] (~250 CPM keystroke interval). At 4+ characters the
         * result set is already small, so all sources run immediately.
         */
        const val SHORT_QUERY_LENGTH = 3
        const val SHORT_FULL_DELAY_MS = 240L
    }
}
