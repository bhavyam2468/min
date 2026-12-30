package dev.bhavyam.min.ui.popup

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.RenderNode
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Backdrop
import dev.bhavyam.min.ui.common.Defocus
import dev.bhavyam.min.ui.common.Themed

/** One thing the menu offers: its glyph, what it says, and what it does ([run] gets its button, for a launch to grow out of). */
class MenuOption(val glyph: Icons.Icon, val label: String, val run: (View) -> Unit)

/**
 * What holding something brings up: everything else goes dark and out of focus, the thing itself
 * stays sharp and comes a little closer, and what it offers slides out from behind it ([MenuButtons]). A touch
 * anywhere else, or back, puts it all back. [home] is what melts behind; [layers] are what may lie over it.
 */
@SuppressLint("ViewConstructor")
class ContextPopup(
    context: Context,
    private val settings: SettingsStore,
    home: Backdrop,
    layers: List<View>,
) : FrameLayout(context), Themed {

    private val buttons = MenuButtons(context, settings) { option, button ->
        option.run(button)
        dismiss(silent = true)
    }
    private val behind = home.claim()
    private val over = layers.map { Defocus(it, Globals.Motion.RECEDE_BLUR * resources.displayMetrics.density) }

    /**
     * The held thing as it looked, drawn over the dark in the place of [source], the real one, which is
     * hidden meanwhile (null: there is none, or it was carried off).
     */
    private val held = RenderNode("held")
    private var source: View? = null
    private val place = IntArray(2)
    private val from = RectF()
    private var heldScale = 1f
    private var pivotShare = 0f

    /** Whether everything else goes dark this time: not while what is behind is still to be touched. */
    private var dims = true
    private var shade = 0
    private var through = false
    private var swallowing = false
    private var choosing = false

    var isShowing = false
        private set

    private val spring = Spring(PRECISION) { p ->
        val dark = if (dims) p.coerceIn(0f, 1f) else 0f
        behind.set(dark * HOME_SHARE)
        for (i in over.indices) over[i].set(dark)
        invalidate()
        if (p <= 0f && !isShowing) {
            visibility = GONE
            letGo()
        }
    }

    init {
        visibility = GONE
        clipChildren = false
        setWillNotDraw(false)
        addView(buttons, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /**
     * Brings [options] out of [anchor], lined up to its [side] (0 left · 1 centre · 2 right; null: the
     * side of the screen it is on). The touch that closes it goes no further, unless it is to go
     * [through] to what it touches (a widget held open can be resized straight away). [quiet] when the
     * hold was felt already. False if there is nothing to offer.
     */
    fun show(options: List<MenuOption>, anchor: View, side: Int? = null, through: Boolean = false, quiet: Boolean = false): Boolean {
        val at = IntArray(2).also(anchor::getLocationInWindow)
        val scale = scaleOf(anchor)
        return show(options, at[0].toFloat(), at[1].toFloat(), anchor.width * scale, anchor.height * scale, side, through, quiet) {
            if (through) return@show
            // As it is at rest, not as it lights up under the finger.
            anchor.isPressed = false
            anchor.jumpDrawablesToCurrentState()
            held.setPosition(0, 0, anchor.width, anchor.height)
            anchor.draw(held.beginRecording(anchor.width, anchor.height))
            held.endRecording()
            heldScale = scale
            // Its own alpha is its own business (it may be fading or dimmed): this one is only for being stood in for.
            anchor.transitionAlpha = 0f
            source = anchor
        }
    }

    /** The real one shows again, in place of its picture. */
    private fun letGo() {
        source?.transitionAlpha = 1f
        source = null
    }

    /** How large [view] is drawn, with everything it is in. */
    private fun scaleOf(view: View): Float {
        var scale = 1f
        var v: View? = view
        while (v != null) {
            scale *= v.scaleX
            v = v.parent as? View
        }
        return scale
    }

    /** Brings [options] out of a point of the window (where empty space was held). */
    fun showAt(options: List<MenuOption>, x: Float, y: Float) = show(options, x, y, 0f, 0f, side = 1, through = false, quiet = false) {}

    private inline fun show(
        options: List<MenuOption>, x: Float, y: Float, w: Float, h: Float, side: Int?, through: Boolean, quiet: Boolean, hold: () -> Unit,
    ): Boolean {
        if (options.isEmpty()) return false
        spring.snapTo(0f)
        isShowing = true
        this.through = through
        dims = !through
        letGo()
        hold()
        val here = IntArray(2).also(::getLocationInWindow)
        from.set(x - here[0], y - here[1], x - here[0] + w, y - here[1] + h)
        val to = side ?: sideOf(from)
        pivotShare = to / 2f
        buttons.bare = dims
        buttons.bind(options)
        buttons.place(from, to, safe())
        visibility = VISIBLE
        buttons.hide()
        buttons.comeOut()
        spring.animateTo(1f, settings.spring(SettingsRegistry.POPUP_MOTION))
        if (!quiet) feel(Haptic.Open)
        return true
    }

    /** Which side of the screen [r] keeps to; as wide as the screen, it reads from the left. */
    private fun sideOf(r: RectF): Int {
        val wide = screen().width.toFloat()
        val lean = r.centerX() / wide
        return if (r.width() > wide * WIDE || lean < LEFT_THIRD) 0 else if (lean > 1f - LEFT_THIRD) 2 else 1
    }

    /** The first time it shows it has never been laid out, so its size is taken from what it fills. */
    private fun screen() = parent as View

    /** Inside the bars and the keyboard, off the edges. */
    private fun safe(): RectF {
        val bars = rootWindowInsets?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        val edge = Globals.Space.EDGE * resources.displayMetrics.density
        return RectF(
            (bars?.left ?: 0) + edge, (bars?.top ?: 0).toFloat(),
            screen().width - (bars?.right ?: 0) - edge, screen().height - (bars?.bottom ?: 0) - Globals.Space.POPUP_APART * resources.displayMetrics.density,
        )
    }

    fun dismiss(silent: Boolean = false) {
        if (!isShowing) return
        isShowing = false
        buttons.goBack()
        spring.animateTo(0f, settings.spring(SettingsRegistry.POPUP_MOTION))
        if (!silent) feel(Haptic.Close)
    }

    /** The held thing is carried off instead: it is the carrier's to draw from here. */
    fun handOver() {
        letGo()
        dismiss(silent = true)
    }

    /** Gone at once (the launcher went to the background). */
    fun reset() {
        isShowing = false
        buttons.hide()
        spring.snapTo(0f)
    }

    override fun onDraw(canvas: Canvas) {
        val p = spring.value
        if (dims) canvas.drawColor(Theme.withAlpha(shade, p.coerceIn(0f, 1f) * Globals.Alpha.POPUP_SHADE))
        val real = source ?: return
        if (!canvas.isHardwareAccelerated) return
        // Out, it stands where it was held; going back it meets the real one wherever that is by now.
        getLocationInWindow(place)
        val hereX = place[0]
        val hereY = place[1]
        real.getLocationInWindow(place)
        val away = p.coerceIn(0f, 1f)
        val left = place[0] - hereX + (from.left - (place[0] - hereX)) * away
        val top = place[1] - hereY + (from.top - (place[1] - hereY)) * away
        val now = scaleOf(real)
        val size = now + (heldScale - now) * away
        val save = canvas.save()
        val s = 1f + (Globals.Motion.LIFT_SCALE - 1f) * p
        canvas.scale(s, s, left + from.width() * pivotShare, top + from.height() / 2f)
        canvas.translate(left, top)
        canvas.scale(size, size)
        canvas.drawRenderNode(held)
        canvas.restoreToCount(save)
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    /** A touch on a button is the buttons'; anywhere else it closes the menu. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            choosing = isShowing && buttons.has(e.x, e.y)
            swallowing = isShowing && !through
            if (!choosing) dismiss()
        }
        if (choosing) buttons.touch(e)
        return choosing || swallowing
    }

    override fun applyTheme(theme: Theme) {
        shade = if (theme.dark) Color.BLACK else theme.bg
        buttons.applyTheme(theme)
    }

    private companion object {
        const val PRECISION = 0.002f

        /** How far home melts for it, of how far it does for search. */
        const val HOME_SHARE = 0.4f

        /** Wider than this share of the screen it has no side; nearer an edge than this, it is on that side. */
        const val WIDE = 0.7f
        const val LEFT_THIRD = 0.4f
    }
}
