package dev.bhavyam.min.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import kotlin.math.roundToInt

/**
 * Plays what a finger feels, in the user's profile and at the phone's own touch-vibration strength.
 *
 * Effects are built once per profile across three hardware tiers — composed primitives (when the
 * motor supports every primitive in the recipe), amplitude-controlled waveforms, or predefined
 * effects — and cached so switching profiles and playing haptics allocate nothing on the hot path.
 * [HapticGate] handles per-recipe throttling, fast-step lightening and priority protection.
 */
class Haptics(context: Context, private val settings: SettingsStore) {

    private val vibrator: Vibrator? = try {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.takeIf { it.hasVibrator() }
    } catch (_: RuntimeException) {
        null
    }

    private val hasAmplitudeControl: Boolean = try {
        vibrator?.hasAmplitudeControl() == true
    } catch (_: RuntimeException) {
        false
    }

    private val supportedPrimitives: BooleanArray = probePrimitives(vibrator)

    private val vibrationAttributes: VibrationAttributes? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
        } else {
            null
        }

    @Suppress("DEPRECATION")
    private val audioAttributes: AudioAttributes? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()
        } else {
            null
        }

    private val cache = arrayOfNulls<Array<Array<VibrationEffect?>>>(HapticProfile.entries.size)
    private val durations = LongArray(Haptic.entries.size)
    private val gate = HapticGate()
    private var effects: Array<Array<VibrationEffect?>>? = null

    init {
        select()
        settings.addListener {
            if (it === SettingsRegistry.HAPTICS) {
                select()
                gate.reset()
            }
        }
    }

    private fun select() {
        val profile = HapticProfile.entries.getOrNull(settings[SettingsRegistry.HAPTICS] - 1)
        if (profile == null || vibrator == null) {
            effects = null
            return
        }
        val haptics = Haptic.entries
        for (i in haptics.indices) durations[i] = profile.recipe(haptics[i]).totalDurationMs.toLong()
        effects = cache[profile.ordinal] ?: buildProfile(profile).also { cache[profile.ordinal] = it }
    }

    private fun buildProfile(profile: HapticProfile): Array<Array<VibrationEffect?>> {
        val haptics = Haptic.entries
        return Array(haptics.size) { h ->
            val recipe = profile.recipe(haptics[h])
            Array(STRENGTHS) { b ->
                val strength = if (STRENGTHS <= 1) 1f else b.toFloat() / (STRENGTHS - 1)
                buildEffect(recipe, strength)
            }
        }
    }

    private fun buildEffect(recipe: HapticRecipe, strength: Float): VibrationEffect? {
        val scale = LEAST + (1f - LEAST) * strength.coerceIn(0f, 1f)
        return when (selectTier(recipe, supportedPrimitives, hasAmplitudeControl)) {
            HapticTier.Primitives -> buildPrimitives(recipe.primitives, scale)
                ?: (if (hasAmplitudeControl) buildWaveform(recipe.pulses, scale) else null)
                ?: buildPredefined(recipe.fallback)
            HapticTier.Waveform -> buildWaveform(recipe.pulses, scale)
                ?: buildPredefined(recipe.fallback)
            HapticTier.Predefined -> buildPredefined(recipe.fallback)
        }
    }

    private fun buildPrimitives(steps: List<PrimitiveStep>, scale: Float): VibrationEffect? = try {
        val comp = VibrationEffect.startComposition()
        for (i in steps.indices) {
            val s = steps[i]
            comp.addPrimitive(
                androidPrimitive(s.primitive),
                (s.scale * scale).coerceIn(MIN_PRIMITIVE_SCALE, 1f),
                s.delayMs.coerceAtLeast(0),
            )
        }
        comp.compose()
    } catch (_: RuntimeException) {
        null
    }

    private fun buildWaveform(pulses: IntArray, scale: Float): VibrationEffect? = try {
        val n = pulses.size / 2
        if (n <= 0) {
            null
        } else {
            val timings = LongArray(n) { pulses[it * 2].toLong().coerceAtLeast(1L) }
            val amplitudes = IntArray(n) {
                val a = pulses[it * 2 + 1]
                if (a == 0) 0 else (a * scale).roundToInt().coerceIn(1, 255)
            }
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        }
    } catch (_: RuntimeException) {
        null
    }

    private fun buildPredefined(fallback: PredefinedFallback): VibrationEffect? = try {
        val id = when (fallback) {
            PredefinedFallback.Tick -> VibrationEffect.EFFECT_TICK
            PredefinedFallback.Click -> VibrationEffect.EFFECT_CLICK
            PredefinedFallback.DoubleClick -> VibrationEffect.EFFECT_DOUBLE_CLICK
            PredefinedFallback.HeavyClick -> VibrationEffect.EFFECT_HEAVY_CLICK
        }
        VibrationEffect.createPredefined(id)
    } catch (_: RuntimeException) {
        null
    }

    fun play(haptic: Haptic, strength: Float) {
        val v = vibrator ?: return
        val table = effects ?: return
        val idx = haptic.ordinal
        val scaled = gate.decide(haptic, strength, durations[idx], SystemClock.uptimeMillis())
        if (scaled < 0f) return
        val bucket = (scaled * (STRENGTHS - 1)).roundToInt().coerceIn(0, STRENGTHS - 1)
        val effect = table[idx][bucket] ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                v.vibrate(effect, vibrationAttributes!!)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, audioAttributes!!)
            }
        } catch (_: RuntimeException) {
            // Motor refused (DND, battery saver, OEM restriction): stay quiet rather than crash.
        }
    }

    private companion object {
        const val STRENGTHS = 6

        /** The lightest a haptic is made, as a share of its full strength. */
        const val LEAST = 0.35f

        /** Lowest scale passed to a hardware primitive so it still registers cleanly. */
        const val MIN_PRIMITIVE_SCALE = 0.05f

        fun androidPrimitive(primitive: HapticPrimitive): Int = when (primitive) {
            HapticPrimitive.Click -> VibrationEffect.Composition.PRIMITIVE_CLICK
            HapticPrimitive.Tick -> VibrationEffect.Composition.PRIMITIVE_TICK
            HapticPrimitive.LowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            HapticPrimitive.QuickRise -> VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
            HapticPrimitive.SlowRise -> VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
            HapticPrimitive.QuickFall -> VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
            HapticPrimitive.Thud -> VibrationEffect.Composition.PRIMITIVE_THUD
        }

        fun probePrimitives(vibrator: Vibrator?): BooleanArray {
            val supported = BooleanArray(HapticPrimitive.entries.size)
            if (vibrator == null) return supported
            return try {
                val res = vibrator.arePrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                )
                if (res.size == supported.size) {
                    supported[HapticPrimitive.Click.ordinal] = res[0]
                    supported[HapticPrimitive.Tick.ordinal] = res[1]
                    supported[HapticPrimitive.LowTick.ordinal] = res[2]
                    supported[HapticPrimitive.QuickRise.ordinal] = res[3]
                    supported[HapticPrimitive.SlowRise.ordinal] = res[4]
                    supported[HapticPrimitive.QuickFall.ordinal] = res[5]
                    supported[HapticPrimitive.Thud.ordinal] = res[6]
                }
                supported
            } catch (_: RuntimeException) {
                supported
            }
        }
    }
}
