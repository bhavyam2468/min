package dev.bhavyam.min.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.LevelView
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.columnGravity
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.settings.SwitchView
import dev.bhavyam.min.ui.viewer.PhotoViewer

/**
 * One result: its [Emblem], its name, then a muted second fact (or, for something that can be done
 * several ways, the way it will be done), and for answers a few lines beneath; something that is on or
 * off ends in a switch. When its ways are open, they show
 * beneath it as tiles ([WaysView]) with the usual one lit.
 *
 * Touch press give, pre-carry hold lift, launch focus/recede, and query-change glide compose
 * through independent channels in [applyTransform] so none ever clobbers another, and recycled rows
 * always reset their touch state cleanly.
 */
@SuppressLint("ViewConstructor")
class ResultRow(
    context: Context,
    private val settings: SettingsStore,
    private val thumbs: Thumbs,
    private val isTopHit: Boolean,
) : LinearLayout(context) {

    var item: SearchItem? = null
        private set

    /** A way was chosen: do it (an index into the item's actions). */
    var onAction: ((ResultRow, Int) -> Unit)? = null

    /** Where this row was on screen before the list changed, for gliding to where it is now. */
    internal var flipFrom = 0f

    /** Whether this row just appeared (it rises and fades in instead of gliding). */
    internal var entering = false

    /** Whether this row is unfolding out of a tapped "N more" section label. */
    internal var unfolding = false

    /** Section category id when placed inside a section (used for "N more" unfold). */
    internal var sectionCategoryId: String? = null

    /** Whether this row was promoted into or newly swapped into the top-hit card. */
    internal var promoted = false

    /** Distance from the bottom of the list (or from the expanding label), for micro-staggered entry. */
    internal var enterIndex = 0

    /** Composed transform channels owned by [ResultList] (glide/unfold + launch emphasis). */
    internal var glideY = 0f
    internal var glideScale = 1f
    internal var glideAlpha = 1f
    internal var launchRole = 0
    internal var launchLevel = 0f

    /** True when tapping this row immediately runs an action (rather than only opening its ways). */
    internal val willActOnTap: Boolean
        get() {
            val it = item ?: return false
            return it.actions.size == 1 || expanded
        }

    private val title = TextView(context).apply {
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }
    private val detail = TextView(context).apply {
        visibility = GONE
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }
    private val line = LinearLayout(context).apply {
        // The top hit stacks its fact under its name; other rows keep it on the name's baseline.
        orientation = if (isTopHit) VERTICAL else HORIZONTAL
        isBaselineAligned = !isTopHit
        addView(title, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, 0f))
        addView(detail, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, 0f))
    }
    private val emblem = Emblem(context, thumbs)
    private val switch = SwitchView(context, settings).apply { visibility = GONE }
    private val head = LinearLayout(context).apply {
        orientation = HORIZONTAL
        addView(emblem)
        addView(line, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(switch)
    }

    /** Whether a hairline parts this row from the one above it, and what it is drawn with. */
    internal var isParted = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val hairline = Paint()

    /** Whether results wore icons when this one was last shown. */
    private var hasIcons = true
    private val photo = WholePhoto(context)
    private val summary = TextView(context).apply {
        ellipsize = TextUtils.TruncateAt.END
        maxLines = if (isTopHit) SUMMARY_LINES_TOP else SUMMARY_LINES
        visibility = GONE
    }
    private val levelView = LevelView(context, settings).apply {
        visibility = GONE
        onChange = { detail.text = item?.detail }
        onRefused = { onAction?.invoke(this@ResultRow, 0) }
    }
    private val checklist = ChecklistView(context, settings)
    private val ways = WaysView(context, settings).apply {
        visibility = GONE
        onWay = { i -> onAction?.invoke(this@ResultRow, i) }
    }
    private var waysRise = 0f
    private val waysReveal = Spring(PRECISION) { p ->
        ways.alpha = p.coerceIn(0f, 1f)
        ways.translationY = (1f - p) * waysRise
    }

    /** 0 at rest … 1 while pressed: row gives subtly under the finger. */
    private var pressLevel = 0f
    private val pressSpring = Spring(PRECISION) { pressLevel = it; applyTransform() }

    /** 0 at rest … 1 while held before carry: row rises slightly to preview pickup. */
    private var liftLevel = 0f
    private var liftRise = 0f
    private var liftElevation = 0f
    private val liftSpring = Spring(PRECISION) { liftLevel = it; applyTransform() }
    private val startLift = Runnable {
        if (isPressed && item != null) liftSpring.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private var theme: Theme? = null
    private var column = 0
    private var expanded = false
    private var selected = 0
    private var lastDetail: String? = null
    private var lastSummary: String? = null
    private var lastTyped: String? = null
    private var lastTitleId: String? = null
    private var lastTitleText: String? = null

    private val press = PressDrawable(settings)
    private val card = GradientDrawable()

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        addView(head, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(photo, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(summary, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(levelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(checklist, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(ways, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        background = if (isTopHit) LayerDrawable(arrayOf(card, press)) else press
        isClickable = true
    }

    override fun onDraw(canvas: Canvas) {
        if (isParted) canvas.drawLine((paddingLeft + line.left).toFloat(), 0f, (width - paddingRight).toFloat(), 0f, hairline)
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        pressSpring.animateTo(if (pressed) 1f else 0f, spec)
        removeCallbacks(startLift)
        if (pressed) {
            if (item != null) postDelayed(startLift, HOLD_LIFT_DELAY_MS)
        } else if (liftLevel > 0f || liftSpring.isRunning) {
            liftSpring.animateTo(0f, spec)
        }
    }

    override fun jumpDrawablesToCurrentState() {
        super.jumpDrawablesToCurrentState()
        removeCallbacks(startLift)
        pressSpring.snapTo(if (isPressed) 1f else 0f)
        if (!isPressed) liftSpring.snapTo(0f)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(startLift)
        super.onDetachedFromWindow()
    }

    /** Applies the composed glide, press-give, pre-carry lift, and launch-focus channels without allocating. */
    internal fun applyTransform() {
        val give = if (isTopHit) PRESS_GIVE_TOP else PRESS_GIVE_ROW
        val s = composeScale(glideScale, pressLevel, give, liftLevel, launchRole, launchLevel)
        scaleX = s
        scaleY = s
        translationY = glideY - liftRise * liftLevel
        translationZ = liftElevation * liftLevel
        alpha = composeAlpha(glideAlpha, launchRole, launchLevel)
    }

    /** Clears all transient press/lift state so recycled rows never start half-pressed. */
    internal fun resetTouchState() {
        removeCallbacks(startLift)
        isPressed = false
        press.jumpToCurrentState()
        pressSpring.snapTo(0f)
        liftSpring.snapTo(0f)
        ways.resetPress()
        checklist.resetPress()
        levelView.resetTouch()
        applyTransform()
    }

    /** Snaps list-owned glide and launch channels back to rest. */
    internal fun resetListTransform() {
        glideY = 0f
        glideScale = 1f
        glideAlpha = 1f
        launchRole = 0
        launchLevel = 0f
        unfolding = false
        applyTransform()
    }

    /** Captures this row's photo (or row bounds) so [PhotoViewer] rises directly out of it. */
    internal fun rememberPhotoOrigin() {
        if (item?.isPhoto == true && photo.width > 0 && photo.height > 0) {
            PhotoViewer.rememberOrigin(photo, photo.radius, photo.bitmap)
        } else if (width > 0 && height > 0) {
            PhotoViewer.rememberOrigin(this, theme?.radiusSurface ?: 0f)
        }
    }

    /**
     * Show [item]. [verb] is the label of its usual way when it has several (shown in place of a
     * detail); [expanded] opens its ways with [selected] picked. The letters [typed] matched are
     * drawn stronger (the top hit's whole name already is). A detail that only says the [heading] it
     * is under again ("Settings") is left out.
     */
    fun bind(item: SearchItem, verb: String?, expanded: Boolean, selected: Int, typed: String, heading: String?) {
        val sameItem = this.item === item
        if (!sameItem) resetTouchState()
        this.item = item
        if (lastTitleId != item.id || lastTitleText != item.title || (!isTopHit && lastTyped != typed)) {
            lastTitleId = item.id
            lastTitleText = item.title
            lastTyped = typed
            title.text = marked(item, typed)
        }
        if (!sameItem || hasIcons != settings[SettingsRegistry.ICONS]) showStart(item)
        switch.visibility = if (item.isSwitch) VISIBLE else GONE
        if (item.isSwitch && switch.isChecked != item.isOn) switch.setChecked(item.isOn, animate = sameItem)
        levelView.bind(item.level)
        checklist.bind(item.checklist)
        val second = (item.detail ?: verb.takeUnless { expanded })?.takeUnless { it == heading }
        if (second != lastDetail) {
            lastDetail = second
            detail.text = second
            detail.visibility = if (second.isNullOrEmpty()) GONE else VISIBLE
        }
        val sum = item.summary
        if (sum != lastSummary) {
            lastSummary = sum
            summary.text = sum
            summary.visibility = if (sum.isNullOrEmpty()) GONE else VISIBLE
            align()
        } else if (!sameItem) {
            align()
        }
        showActions(expanded, selected)
    }

    private fun marked(item: SearchItem, typed: String): CharSequence {
        val strong = theme?.strong
        val key = item.keys.firstOrNull()
        if (isTopHit || strong == null || typed.isEmpty() || key == null || key.text.length != item.title.length) return item.title
        val ranges = FuzzyMatcher.matchedRanges(typed, key)
        if (ranges.isEmpty()) return item.title
        val len = item.title.length
        return SpannableString(item.title).apply {
            for (i in ranges.indices step 2) {
                val start = ranges[i].coerceIn(0, len)
                val end = ranges[i + 1].coerceIn(start, len)
                if (end > start) setSpan(TypefaceSpan(strong), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    /** Its emblem before the name, unless the user wants names alone (a colour typed still shows itself); a photo is shown whole, under the name, instead. */
    private fun showStart(item: SearchItem) {
        hasIcons = settings[SettingsRegistry.ICONS]
        val wears = !item.isPhoto && (hasIcons || item.swatch != null)
        emblem.visibility = if (wears) VISIBLE else GONE
        if (item.isPhoto) {
            photo.show(thumbs.get(item, Globals.Space.PHOTO_PX) { if (this.item === item) showStart(item) })
        } else {
            photo.show(null)
            if (wears) emblem.show(item)
        }
    }

    /** Lines up with the apps on home — except answers and lists, which always read from the left. */
    private fun align() {
        val reads = !item?.summary.isNullOrEmpty() || item?.checklist != null
        val side = columnGravity(if (reads) 0 else column)
        line.gravity = side
        head.gravity = Gravity.CENTER_VERTICAL
        summary.gravity = side
        gravity = side
    }

    private fun showActions(open: Boolean, pick: Int) {
        val item = item ?: return
        val opening = open && !expanded
        val prevPick = selected
        expanded = open
        selected = pick
        if (!open) {
            if (ways.visibility != GONE) {
                waysReveal.snapTo(0f)
                ways.visibility = GONE
            }
            return
        }
        ways.bind(item.actions, pick, glide = !opening && prevPick != pick)
        if (ways.visibility != VISIBLE) ways.visibility = VISIBLE
        if (opening) {
            waysReveal.snapTo(0f)
            waysReveal.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        }
    }

    /** Lines the row up the way the apps on home are lined up ([column]: 0 left · 1 centre · 2 right). */
    fun applyTheme(theme: Theme, column: Int) {
        this.theme = theme
        this.column = column
        val size = if (isTopHit) Globals.Type.TOP_HIT else Globals.Type.RESULT
        title.style(theme, size, strong = isTopHit)
        detail.style(theme, Globals.Type.DETAIL, theme.muted)
        summary.style(theme, Globals.Type.DETAIL, theme.muted)
        summary.setLineSpacing(0f, SUMMARY_LEADING)
        val detailParams = detail.layoutParams as LayoutParams
        if (isTopHit) detailParams.topMargin = theme.dp(Globals.Space.TOP_HIT_LINE_GAP).toInt()
        else detailParams.marginStart = theme.em(DETAIL_GAP_EM).toInt()
        align()
        val gap = (theme.em(Globals.Space.RESULT_GAP) * theme.density).toInt()
        val padY = theme.dp(if (isTopHit) Globals.Space.CARD_PAD_Y else Globals.Space.RESULT_PAD).toInt()
        val padX = theme.dp(if (isTopHit) Globals.Space.CARD_PAD_Y else Globals.Space.RESULT_BLEED).toInt()
        setPadding(padX, padY, padX, padY)
        (summary.layoutParams as LayoutParams).topMargin = gap
        (photo.layoutParams as LayoutParams).topMargin = gap
        photo.maxHeight = theme.dp(Globals.Space.PHOTO_MAX_HEIGHT).toInt()
        // Inside the top hit's card they curve with the card; on their own they are surfaces themselves.
        val corner = if (isTopHit) theme.radiusInner else theme.radiusSurface
        photo.radius = corner
        levelView.applyTheme(theme, corner)
        (levelView.layoutParams as LayoutParams).topMargin = if (isTopHit) padY else gap
        checklist.applyTheme(theme)
        (checklist.layoutParams as LayoutParams).topMargin = gap
        (ways.layoutParams as LayoutParams).topMargin = if (isTopHit) padY else gap
        ways.applyTheme(theme)
        waysRise = theme.dp(Globals.Motion.RESULTS_RISE)
        liftRise = theme.dp(HOLD_LIFT_RISE_DP)
        liftElevation = theme.elevation * HOLD_LIFT_ELEVATION_SHARE
        press.color = theme.pressed
        press.radius = theme.radiusSurface
        card.cornerRadius = theme.radiusSurface
        card.setColor(theme.glass)
        emblem.applyTheme(theme, theme.dp(if (isTopHit) Globals.Space.EMBLEM_TOP else Globals.Space.EMBLEM).toInt())
        (emblem.layoutParams as LayoutParams).marginEnd = theme.dp(Globals.Space.EMBLEM_GAP).toInt()
        switch.applyTheme(theme)
        hairline.color = Theme.withAlpha(theme.text, Globals.Alpha.HAIRLINE)
        hairline.strokeWidth = theme.dp(Globals.Space.HAIRLINE)
        item?.let(::showStart)
    }

    companion object {
        private const val PRECISION = 0.001f
        private const val DETAIL_GAP_EM = 0.5f
        private const val SUMMARY_LINES = 2
        private const val SUMMARY_LINES_TOP = 8
        private const val SUMMARY_LEADING = 1.3f

        /** Subtle press-down scale give while touched. */
        private const val PRESS_GIVE_ROW = 0.015f
        private const val PRESS_GIVE_TOP = 0.020f

        /** Pre-carry hold lift: starts after [HOLD_LIFT_DELAY_MS] of holding still, before long-press fires. */
        private const val HOLD_LIFT_DELAY_MS = 160L
        private const val HOLD_LIFT_SCALE = 0.024f
        private const val HOLD_LIFT_RISE_DP = 2.5f
        private const val HOLD_LIFT_ELEVATION_SHARE = 0.45f

        /** Launch emphasis: chosen row comes forward while siblings step back. */
        private const val LAUNCH_FORWARD_SCALE = 0.022f
        private const val LAUNCH_BACK_SCALE = 0.024f
        private const val LAUNCH_BACK_DIM = 0.52f

        /** Composes glide, press give, pre-carry lift, and launch focus/recede scales cleanly. */
        internal fun composeScale(
            glideScale: Float,
            pressLevel: Float,
            pressGive: Float,
            liftLevel: Float,
            launchRole: Int,
            launchLevel: Float,
        ): Float {
            val pressScale = 1f - pressGive * pressLevel
            val liftScale = 1f + HOLD_LIFT_SCALE * liftLevel
            val launchScale = when {
                launchRole > 0 -> 1f + LAUNCH_FORWARD_SCALE * launchLevel
                launchRole < 0 -> 1f - LAUNCH_BACK_SCALE * launchLevel
                else -> 1f
            }
            return glideScale * pressScale * liftScale * launchScale
        }

        /** Composes glide alpha with sibling launch recede dimming. */
        internal fun composeAlpha(glideAlpha: Float, launchRole: Int, launchLevel: Float): Float {
            val launchAlpha = if (launchRole < 0) 1f - LAUNCH_BACK_DIM * launchLevel else 1f
            return (glideAlpha * launchAlpha).coerceIn(0f, 1f)
        }
    }
}
