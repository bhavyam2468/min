package dev.bhavyam.min.ui.chat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Outline
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.chat.Chat
import dev.bhavyam.min.chat.Chats
import dev.bhavyam.min.chat.Source
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.IconButton
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style

/**
 * A conversation with the AI, which the search bar itself grows into: the first answer opens a small
 * frosted card out of the bar, every question after it makes the card taller, and once the talk is as
 * tall as the screen the card is the screen. What it grew over gives way to it ([onGrow], 0 … 1).
 * Going back, the card closes into the bar again.
 */
@SuppressLint("ViewConstructor")
class ChatLayer(
    context: Context,
    private val settings: SettingsStore,
    private val chats: Chats,
    private val onGrow: (Float) -> Unit,
    private val onClosed: () -> Unit,
) : FrameLayout(context), Themed {

    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        isFillViewport = true
        isVerticalFadingEdgeEnabled = true
        addView(FrameLayout(context).apply { addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)) })
    }
    private val back = IconButton(context, Icons.back, settings, "Back").apply { setOnClickListener { close() } }
    private val input = EditText(context).apply {
        hint = "Ask more"
        background = null
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_FULLSCREEN
        // Wraps onto more lines, while the keyboard's Enter still sends.
        setHorizontallyScrolling(false)
        maxLines = MAX_LINES
        setOnEditorActionListener { _, _, _ -> send(); true }
    }
    private val send = IconButton(context, Icons.send, settings, "Send", inBar = true).apply { setOnClickListener { send() } }
    private val barShape = GradientDrawable()
    private val bar = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = barShape
        addView(input, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(send)
    }
    private val hairline = View(context)
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(back)
        addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(hairline, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 1))
        addView(bar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private val glass = ColorDrawable()

    /** The card. It is always laid out as tall as the screen; only how much of it shows changes, so nothing inside ever jumps. */
    private val pane = FrameLayout(context).apply {
        background = glass
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(shape.left.toInt(), shape.top.toInt(), shape.right.toInt(), shape.bottom.toInt(), corner)
        }
        addView(column)
    }
    private val bubbles = ArrayList<TextView>()
    private var theme: Theme? = null
    private var chat: Chat? = null
    private val from = RectF()

    /** What shows of the pane now, and its corner. */
    private val shape = RectF()
    private var corner = 0f

    /** How far (px) the card reaches past the bar on each side. */
    private var wider = 0f

    /** 0 the bar it came from … 1 its own size. */
    private val grow = Spring(PRECISION) { reshape() }.also { it.onRest = ::settled }

    /** How tall (px) the talk above the bar is. */
    private val talk = Spring(1f) { reshape() }

    /** How far (px) the bar still is from where it was laid out: the keyboard came or went, and it glides after it. */
    private val follow = Spring(1f) { reshape() }

    /** 0 a card out of the bar … 1 the whole screen. */
    private val full = Spring(PRECISION) { reshape() }

    /** The newest bubble comes in: 0 … 1. */
    private val arrive = Spring(PRECISION) { p ->
        list.getChildAt(shown - 1)?.let {
            it.alpha = p.coerceIn(0f, 1f)
            it.translationY = (1f - p) * Globals.Motion.RESULTS_RISE * resources.displayMetrics.density
        }
    }
    private var shown = 0
    private val changed: () -> Unit = { render() }

    var isOpen = false
        private set

    init {
        visibility = GONE
        addView(pane)
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        bar.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (!isOpen || top == oldTop && bottom == oldBottom) return@addOnLayoutChangeListener
            if (oldBottom > 0 && bottom != oldBottom && grow.value > 0f) {
                follow.snapTo(follow.value + oldBottom - bottom)
                follow.animateTo(0f, settings.spring(SettingsRegistry.SEARCH_MOTION))
            }
            reshape()
        }
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        setOnApplyWindowInsetsListener { _, insets ->
            val p = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            column.setPadding(p.left, p.top, p.right, p.bottom)
            toEnd()
            insets
        }
    }

    /** Opens [chat] out of [source]: the search bar, whose keyboard it keeps, or a line of settings. */
    fun open(chat: Chat, source: View, typing: Boolean) {
        val at = IntArray(2)
        source.getLocationInWindow(at)
        from.set(at[0].toFloat(), at[1].toFloat(), (at[0] + source.width).toFloat(), (at[1] + source.height).toFloat())
        this.chat = chat
        if (!isOpen) chats.addListener(changed)
        isOpen = true
        visibility = VISIBLE
        talk.snapTo(0f)
        follow.snapTo(0f)
        full.snapTo(0f)
        shown = 0
        render()
        if (typing) input.requestFocus()
        feel(Haptic.Open)
        grow.animateTo(1f, settings.spring(SettingsRegistry.SEARCH_MOTION))
    }

    /** As tall as what was said, until that is all the room there is: then it is the screen. */
    private fun fit() {
        if (!isOpen || scroll.height == 0) return
        val room = scroll.height.toFloat()
        val tall = minOf(list.height.toFloat(), room)
        val whole = 1f - ((room - tall) / (NEARLY_DP * resources.displayMetrics.density)).coerceIn(0f, 1f)
        val spec = settings.spring(SettingsRegistry.SEARCH_MOTION)
        if (talk.target != tall) talk.animateTo(tall, spec)
        if (full.target != whole) full.animateTo(whole, spec)
    }

    /** Puts the card where its springs are. Runs every frame while it moves: allocates nothing. */
    private fun reshape() {
        val t = theme ?: return
        val g = grow.value.coerceIn(0f, 1f)
        val f = full.value.coerceIn(0f, 1f)
        fun mix(a: Float, b: Float, p: Float) = a + (b - a) * p
        val away = follow.value
        scroll.translationY = away
        hairline.translationY = away
        bar.translationY = away
        val top = bar.top + away - talk.value
        shape.set(
            mix(from.left, mix(bar.left - wider, 0f, f), g),
            mix(from.top, mix(top, 0f, f), g),
            mix(from.right, mix(bar.right + wider, width.toFloat(), f), g),
            mix(from.bottom, mix(bar.bottom + away, height.toFloat(), f), g),
        )
        corner = t.radiusSurface * (1f - f * g)
        pane.invalidateOutline()
        glass.color = Theme.mix(t.glassBar, Theme.withAlpha(t.bg, Globals.Alpha.BACKDROP_SCRIM), f * g)
        pane.alpha = (g * FADE).coerceIn(0f, 1f)
        // Closing, the words blur away under the dust they turn into.
        // Opening, they wait until the bar's own have gone.
        val there = if (isOpen) ((g - WAIT) / (1f - WAIT)).coerceIn(0f, 1f) else g * g
        column.alpha = there
        back.alpha = f
        back.visibility = if (f > 0f) VISIBLE else INVISIBLE
        barShape.alpha = (f * OPAQUE).toInt()
        hairline.alpha = 1f - f
        onGrow(g)
    }

    private fun settled() {
        if (isOpen || grow.isRunning) return
        visibility = GONE
        chat = null
    }

    fun close() {
        if (!isOpen) return
        leave()
        feel(Haptic.Close)
        grow.animateTo(0f, settings.spring(SettingsRegistry.SEARCH_MOTION))
        onClosed()
    }

    /** Gone at once (the launcher went to the background); the reply is still taken. */
    fun reset() {
        if (isOpen) leave()
        grow.snapTo(0f)
        settled()
    }

    /** Closed, it may still be shrinking: touches are already for what is under it. */
    override fun dispatchTouchEvent(e: MotionEvent) = isOpen && super.dispatchTouchEvent(e)

    /** Beside the card, a tap goes back; nothing reaches what is under it. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP && !shape.contains(e.x, e.y)) close()
        return true
    }

    private fun leave() {
        isOpen = false
        chats.removeListener(changed)
        input.text.clear()
        input.clearFocus()
    }

    private fun send() {
        val chat = chat ?: return
        val text = input.text.trim().toString()
        if (text.isEmpty() || chat.writing != null) return
        feel(Haptic.Do)
        input.text.clear()
        chats.send(chat, text)
    }

    private fun render() {
        val chat = chat ?: return
        val extra = chat.writing != null || chat.error != null
        val count = chat.messages.size + if (extra) 1 else 0
        while (bubbles.size < count) bubbles += TextView(context).also {
            it.movementMethod = LinkMovementMethod.getInstance()
            it.defaultFocusHighlightEnabled = false
            list.addView(it, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }
        for (i in bubbles.indices) {
            val bubble = bubbles[i]
            bubble.visibility = if (i < count) VISIBLE else GONE
            if (i >= count) continue
            val message = chat.messages.getOrNull(i)
            val words: CharSequence = when {
                message != null -> if (message.sources.isEmpty()) message.text else withSources(message.text, message.sources)
                chat.error != null -> "${chat.error}\nTap to try again"
                else -> chat.writing.orEmpty().ifEmpty { "…" }
            }
            if (bubble.text.toString() != words.toString()) bubble.text = words
            if (message == null && chat.error != null) bubble.setOnClickListener { chats.send(chat, null) } else {
                bubble.setOnClickListener(null)
                bubble.isClickable = false
            }
            dress(bubble, message?.mine == true, quiet = message == null && chat.error != null)
        }
        if (count > shown && shown > 0) {
            for (b in bubbles) {
                b.alpha = 1f
                b.translationY = 0f
            }
            shown = count
            arrive.snapTo(0f)
            arrive.animateTo(1f, settings.spring(SettingsRegistry.RESULTS_MOTION))
        }
        shown = count
        toEnd()
    }

    private fun withSources(text: String, sources: List<Source>) = SpannableStringBuilder(text).apply {
        append("\n\n")
        sources.forEachIndexed { i, s ->
            if (i > 0) append(" · ")
            append(s.title, URLSpan(s.url), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun toEnd() = post { scroll.fullScroll(FOCUS_DOWN) }

    private fun dress(bubble: TextView, mine: Boolean, quiet: Boolean) {
        val t = theme ?: return
        bubble.style(t, Globals.Type.ROW, if (quiet) t.muted else if (mine) t.primary.on else t.text)
        bubble.setLinkTextColor(t.primary.ink)
        bubble.maxWidth = if (mine) (resources.displayMetrics.widthPixels * WIDEST).toInt() else Int.MAX_VALUE
        // What the user said is a bubble; the reply is simply written on the glass.
        bubble.background = if (!mine) null else GradientDrawable().apply {
            setColor(t.primary.color)
            cornerRadius = t.radiusInner
        }
        val x = if (mine) t.dp(Globals.Space.CARD_PAD_Y).toInt() else 0
        val y = t.dp(Globals.Space.SWATCH_GAP).toInt()
        bubble.setPadding(x, y, x, y)
        (bubble.layoutParams as LinearLayout.LayoutParams).apply {
            gravity = if (mine) Gravity.END else Gravity.START
            topMargin = if (bubble === bubbles.first()) 0 else y
        }
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        back.applyTheme(theme)
        send.applyTheme(theme)
        input.style(theme, Globals.Type.INPUT)
        input.setHintTextColor(theme.muted)
        barShape.setColor(theme.glassBar)
        barShape.cornerRadius = theme.radiusSurface
        hairline.setBackgroundColor(Theme.withAlpha(theme.text, Globals.Alpha.HAIRLINE))
        val edge = theme.dp(Globals.Space.EDGE).toInt()
        val inside = theme.dp(Globals.Space.SWATCH_GAP).toInt()
        // As much room beside the words as above them.
        val pad = theme.dp(Globals.Space.CARD_PAD_Y).toInt()
        wider = theme.dp(WIDER_DP)
        val side = edge - wider.toInt() + pad
        list.setPadding(side, pad, side, inside)
        input.setPadding(theme.dp(Globals.Space.CARD_PAD).toInt(), inside, 0, inside)
        // Exactly where the search bar is, so growing out of it moves nothing.
        bar.minimumHeight = theme.dp(Globals.Space.FIELD_HEIGHT).toInt()
        (bar.layoutParams as MarginLayoutParams).setMargins(edge, 0, edge, theme.dp(Globals.Space.FIELD_BOTTOM).toInt())
        (hairline.layoutParams as MarginLayoutParams).setMargins(side, 0, side, 0)
        render()
        reshape()
    }

    private companion object {
        const val PRECISION = 0.001f
        const val MAX_LINES = 5
        const val OPAQUE = 255

        /** It is all there by a third of the way out of the bar. */
        const val FADE = 3f

        /** How far the card is open before its words come in. */
        const val WAIT = 0.35f

        const val WIDER_DP = 12f

        /** The widest a question gets, as a share of the screen. */
        const val WIDEST = 0.7f

        /** Within this much (dp) of the top it starts turning into the screen. */
        const val NEARLY_DP = 110f
    }
}
