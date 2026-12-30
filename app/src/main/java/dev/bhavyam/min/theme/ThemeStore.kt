package dev.bhavyam.min.theme

import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.view.Choreographer
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec

/**
 * Owns the live [Tokens] and the [Theme] derived from them. Changes are coalesced to one derive +
 * one listener pass per frame, so the home editor can push tokens on every touch event. Held upright
 * and on its side home has a look of its own ([turn]); the second starts out as a copy of the first.
 */
class ThemeStore(
    private val prefs: SharedPreferences,
    private val resources: Resources,
    val fonts: Fonts,
) {
    /** Hard appearance lock (0 Adaptive · 1 Dark · 2 Light): overrides wallpaper/album-art surface changes. */
    var appearanceLock: Int = 0
        set(value) {
            if (field == value) return
            field = value
            refresh()
        }

    /** Whether the look is the one for a phone on its side. */
    var wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        private set

    var tokens: Tokens = load()
        private set
    var theme: Theme = derive()
        private set

    private val listeners = ArrayList<(Theme) -> Unit>()
    private var publishPending = false
    private val publish = Choreographer.FrameCallback {
        publishPending = false
        theme = derive()
        for (i in listeners.indices) listeners[i](theme)
    }

    private var morphFrom = tokens
    private var morphTo = tokens
    private val morph = Spring(MORPH_PRECISION) { p -> update(Tokens.lerp(morphFrom, morphTo, p.coerceIn(0f, 1f))) }

    /** Whether it is gliding to other tokens right now. */
    val isMorphing get() = morph.isRunning

    fun addListener(listener: (Theme) -> Unit) {
        listeners += listener
        listener(theme)
    }

    fun removeListener(listener: (Theme) -> Unit) {
        listeners -= listener
    }

    /** Live update (a drag frame): applied on the next frame, not persisted. */
    fun update(next: Tokens) {
        tokens = next
        if (!publishPending) {
            publishPending = true
            Choreographer.getInstance().postFrameCallback(publish)
        }
    }

    /** Glide every continuous token to [target] (reset, shuffle, undo) and keep it when [persist] is true; discrete ones switch at once. */
    fun morphTo(target: Tokens, spec: SpringSpec, persist: Boolean = true) {
        morphFrom = tokens
        morphTo = target
        morph.snapTo(0f)
        morph.animateTo(1f, spec)
        if (persist) persist(target)
    }

    /**
     * The user's own colours while something else's are worn over them for a while (an album cover's):
     * these are what is kept, whatever is worn.
     */
    var under: Palette? = null

    /** The look as it is kept: in the user's own colours. */
    fun own(t: Tokens = tokens) = under?.on(t) ?: t

    /** The phone was turned: goes over to the look for that way up. False if it already was. */
    fun turn(wide: Boolean): Boolean {
        if (wide == this.wide) return false
        morph.stop()
        this.wide = wide
        under = null
        update(load())
        return true
    }

    /** Keep the current tokens (the end of a drag or tap). */
    fun save() = persist(tokens)

    private fun persist(t: Tokens) {
        prefs.edit().putString(if (wide) KEY_WIDE else KEY, own(t).toJson().toString()).apply()
    }

    /** Pixel values depend on display metrics: re-derive after a density or font-scale change. */
    fun refresh() = update(tokens)

    /** Derives a [Theme] for an arbitrary [Tokens] snapshot (e.g. target wallpaper baking). */
    fun derive(t: Tokens): Theme {
        val locked = when (appearanceLock) {
            LOCK_DARK -> t.copy(light = 0f)
            LOCK_LIGHT -> t.copy(light = Tokens.LIGHT_GROUND)
            else -> t
        }
        return Theme.derive(locked, fonts, resources.displayMetrics)
    }

    private fun derive() = derive(tokens)

    private fun load(): Tokens = ((if (wide) prefs.getString(KEY_WIDE, null) else null) ?: prefs.getString(KEY, null))?.let { Tokens.parse(it, Globals.DEFAULT_TOKENS) } ?: Globals.DEFAULT_TOKENS

    private companion object {
        const val KEY = "tokens"
        const val KEY_WIDE = "tokens_wide"
        const val MORPH_PRECISION = 0.001f
        const val LOCK_DARK = 1
        const val LOCK_LIGHT = 2
    }
}
