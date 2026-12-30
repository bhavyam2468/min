package dev.bhavyam.min.settings

import android.content.SharedPreferences
import dev.bhavyam.min.motion.SpringSpec
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Typed, persistent values for the registry's settings, with change listeners. */
class SettingsStore(private val prefs: SharedPreferences) {

    private val listeners = ArrayList<(SettingItem) -> Unit>()
    private val specs = HashMap<MotionSetting, SpringSpec>()

    operator fun get(setting: Toggle): Boolean = prefs.getBoolean(setting.key, setting.default)

    operator fun get(setting: Choice): Int = prefs.getInt(setting.key, setting.default).coerceIn(0, setting.options.lastIndex)

    operator fun get(setting: Text): String = prefs.getString(setting.key, setting.default) ?: setting.default

    fun pace(feel: Feel): Float = prefs.getFloat(feel.paceKey, feel.follows?.let(::pace) ?: MIDDLE)

    fun bounce(feel: Feel): Float = prefs.getFloat(feel.bounceKey, feel.follows?.let(::bounce) ?: MIDDLE)

    /** Whether [feel] has a value of its own. */
    fun hasOwn(feel: Feel): Boolean = prefs.contains(feel.paceKey) || prefs.contains(feel.bounceKey)

    operator fun set(setting: Toggle, value: Boolean) {
        prefs.edit().putBoolean(setting.key, value).apply()
        changed(setting)
    }

    operator fun set(setting: Choice, value: Int) {
        prefs.edit().putInt(setting.key, value.coerceIn(0, setting.options.lastIndex)).apply()
        changed(setting)
    }

    operator fun set(setting: Text, value: String) {
        prefs.edit().putString(setting.key, value.trim()).apply()
        changed(setting)
    }

    fun setFeel(feel: Feel, pace: Float, bounce: Float) {
        prefs.edit().putFloat(feel.paceKey, pace.coerceIn(0f, 1f)).putFloat(feel.bounceKey, bounce.coerceIn(0f, 1f)).apply()
        changed(feel)
    }

    /** Forget [feel]'s own value, so it follows again. */
    fun follow(feel: Feel) {
        prefs.edit().remove(feel.paceKey).remove(feel.bounceKey).apply()
        changed(feel)
    }

    /**
     * The spring for [motion] under the user's feel for its moment: pace scales stiffness from ½× to 2× (today's
     * look at the middle), bounce scales the motion's own bounce (one with none gains its [MotionSetting.play] past the middle) and is capped,
     * so nothing ever wobbles out of control.
     */
    fun spring(motion: MotionSetting): SpringSpec = specs.getOrPut(motion) { spring(motion, pace(motion.feel), bounce(motion.feel)) }

    /** [motion]'s spring at an arbitrary feel (the Feel pad previews with it). */
    fun spring(motion: MotionSetting, pace: Float, bounce: Float): SpringSpec {
        val stiffness = motion.stiffness * 4f.pow(pace - MIDDLE)
        val scale = if (bounce <= MIDDLE) bounce / MIDDLE else 1f + (bounce - MIDDLE) * BOUNCE_GAIN
        return SpringSpec(stiffness, 1f - min(BOUNCE_CAP, motion.bounce * scale + motion.play * max(0f, bounce - MIDDLE) / MIDDLE))
    }

    fun addListener(listener: (SettingItem) -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: (SettingItem) -> Unit) {
        listeners -= listener
    }

    private companion object {
        const val MIDDLE = 0.5f
        const val BOUNCE_GAIN = 1.2f
        const val BOUNCE_CAP = 0.6f
    }

    private fun changed(setting: SettingItem) {
        specs.clear()
        for (i in listeners.indices) listeners[i](setting)
    }
}
