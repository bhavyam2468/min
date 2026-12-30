package dev.bhavyam.min.haptics

/** Framework-free primitive vocabulary, mapped to `VibrationEffect.Composition` in [Haptics]. */
enum class HapticPrimitive {
    Click,
    Tick,
    LowTick,
    QuickRise,
    SlowRise,
    QuickFall,
    Thud,
}

/** Hardware capability tier chosen for a [HapticRecipe]. */
internal enum class HapticTier {
    Primitives,
    Waveform,
    Predefined,
}

/** Chooses the richest tier supported by the motor for [recipe]. */
internal fun selectTier(
    recipe: HapticRecipe,
    supportedPrimitives: BooleanArray,
    hasAmplitudeControl: Boolean,
): HapticTier {
    if (recipe.primitives.isNotEmpty() && supportsAllPrimitives(recipe.primitives, supportedPrimitives)) {
        return HapticTier.Primitives
    }
    return if (hasAmplitudeControl) HapticTier.Waveform else HapticTier.Predefined
}

private fun supportsAllPrimitives(steps: List<PrimitiveStep>, supported: BooleanArray): Boolean {
    for (i in steps.indices) {
        val idx = steps[i].primitive.ordinal
        if (idx >= supported.size || !supported[idx]) return false
    }
    return true
}

/** One primitive step in a composed haptic: [primitive], its [scale] (0 … 1), and pause before it ([delayMs]). */
class PrimitiveStep(val primitive: HapticPrimitive, val scale: Float, val delayMs: Int = 0)

/** Fallback effect for motors with neither primitives nor amplitude control. */
enum class PredefinedFallback {
    Tick,
    Click,
    DoubleClick,
    HeavyClick,
}

/**
 * Plain data recipe for one [Haptic] in one [HapticProfile], feeding all three hardware tiers:
 * primitives (Tier 1), amplitude-controlled waveforms (Tier 2), and predefined effects (Tier 3).
 *
 * [pulses] is alternating `(durationMs, amplitude 0..255)` pairs; zero amplitude is a silent gap.
 */
class HapticRecipe(
    val pulses: IntArray,
    val primitives: List<PrimitiveStep>,
    val fallback: PredefinedFallback,
) {
    /** The same, [by] times as strong, as far as a motor goes. */
    fun firmer(by: Float) = HapticRecipe(
        pulses = IntArray(pulses.size) { i -> if (i % 2 == 0) pulses[i] else (pulses[i] * by).toInt().coerceAtMost(MOST_AMPLITUDE) },
        primitives = primitives.map { PrimitiveStep(it.primitive, (it.scale * by).coerceAtMost(1f), it.delayMs) },
        fallback = fallback,
    )

    /** Total span of the waveform in ms, including silent gaps between pulses. */
    val totalDurationMs: Int

    /** Time the motor is actually energized (amplitude > 0), in ms. */
    val motorDurationMs: Int

    init {
        var total = 0
        var motor = 0
        var i = 0
        while (i + 1 < pulses.size) {
            val ms = pulses[i]
            val amp = pulses[i + 1]
            total += ms
            if (amp > 0) motor += ms
            i += 2
        }
        totalDurationMs = total
        motorDurationMs = motor
    }
}

/** The strongest a motor goes. */
private const val MOST_AMPLITUDE = 255

/** How much firmer than a step a wheel's notch is. */
private const val NOTCH = 1.35f

private fun r(fallback: PredefinedFallback, prims: List<PrimitiveStep>, vararg pulses: Int) =
    HapticRecipe(pulses, prims, fallback)

private fun p(primitive: HapticPrimitive, scale: Float, delayMs: Int = 0) =
    PrimitiveStep(primitive, scale, delayMs)

/**
 * Five ways min can feel under the finger. Every [Haptic] is tuned individually per profile:
 * [Haptic.Step] stays under 20 ms motor time so fast slides stay distinct, and only [Haptic.Arrive]
 * stretches past 150 ms to match the unlock wash.
 */
enum class HapticProfile(private val recipes: Map<Haptic, HapticRecipe>) {

    /** Tiny, sharp and dry — like a machined micro-switch. */
    Crisp(
        mapOf(
            Haptic.Step to r(PredefinedFallback.Tick, listOf(p(HapticPrimitive.Tick, 0.45f)), 5, 155),
            Haptic.Arm to r(PredefinedFallback.Click, listOf(p(HapticPrimitive.Click, 0.85f)), 8, 235),
            Haptic.Disarm to r(PredefinedFallback.Tick, listOf(p(HapticPrimitive.LowTick, 0.45f)), 5, 140),
            Haptic.Do to r(PredefinedFallback.Click, listOf(p(HapticPrimitive.Click, 1.0f)), 9, 255),
            Haptic.On to r(
                PredefinedFallback.DoubleClick,
                listOf(p(HapticPrimitive.Tick, 0.5f), p(HapticPrimitive.Click, 1.0f, 22)),
                5, 145, 22, 0, 9, 255,
            ),
            Haptic.Off to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.Click, 0.85f), p(HapticPrimitive.LowTick, 0.45f, 22)),
                8, 235, 22, 0, 5, 125,
            ),
            Haptic.Lift to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.QuickRise, 0.75f)),
                6, 170, 16, 0, 9, 240,
            ),
            Haptic.Land to r(PredefinedFallback.HeavyClick, listOf(p(HapticPrimitive.Thud, 0.9f)), 11, 255),
            Haptic.Open to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.Tick, 0.45f), p(HapticPrimitive.QuickRise, 0.65f, 24)),
                5, 135, 24, 0, 7, 205,
            ),
            Haptic.Close to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.QuickFall, 0.6f), p(HapticPrimitive.LowTick, 0.35f, 22)),
                7, 195, 22, 0, 5, 115,
            ),
            Haptic.End to r(
                PredefinedFallback.DoubleClick,
                listOf(p(HapticPrimitive.Click, 0.8f), p(HapticPrimitive.Tick, 0.6f, 18)),
                6, 220, 18, 0, 6, 190,
            ),
            Haptic.No to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Click, 0.9f),
                    p(HapticPrimitive.Click, 0.9f, 26),
                    p(HapticPrimitive.Click, 0.75f, 26),
                ),
                8, 240, 26, 0, 8, 240, 26, 0, 8, 210,
            ),
            Haptic.Arrive to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.LowTick, 0.35f),
                    p(HapticPrimitive.Tick, 0.55f, 46),
                    p(HapticPrimitive.Click, 0.75f, 46),
                    p(HapticPrimitive.Click, 0.95f, 46),
                ),
                5, 110, 46, 0, 6, 150, 46, 0, 7, 195, 46, 0, 10, 245,
            ),
        ),
    ),

    /** Low, weighted thuds — solid glass and brass detents. */
    Deep(
        mapOf(
            Haptic.Step to r(PredefinedFallback.Tick, listOf(p(HapticPrimitive.LowTick, 0.65f)), 14, 175),
            Haptic.Arm to r(PredefinedFallback.HeavyClick, listOf(p(HapticPrimitive.Thud, 0.85f)), 24, 235),
            Haptic.Disarm to r(PredefinedFallback.Tick, listOf(p(HapticPrimitive.LowTick, 0.55f)), 16, 155),
            Haptic.Do to r(PredefinedFallback.HeavyClick, listOf(p(HapticPrimitive.Thud, 1.0f)), 26, 255),
            Haptic.On to r(
                PredefinedFallback.HeavyClick,
                listOf(p(HapticPrimitive.LowTick, 0.6f), p(HapticPrimitive.Thud, 1.0f, 28)),
                14, 170, 28, 0, 26, 255,
            ),
            Haptic.Off to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.Thud, 0.9f), p(HapticPrimitive.LowTick, 0.5f, 28)),
                24, 240, 28, 0, 14, 145,
            ),
            Haptic.Lift to r(
                PredefinedFallback.HeavyClick,
                listOf(p(HapticPrimitive.SlowRise, 0.85f)),
                12, 160, 14, 245,
            ),
            Haptic.Land to r(PredefinedFallback.HeavyClick, listOf(p(HapticPrimitive.Thud, 1.0f)), 32, 255),
            Haptic.Open to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.LowTick, 0.55f), p(HapticPrimitive.Thud, 0.8f, 32)),
                16, 160, 32, 0, 22, 220,
            ),
            Haptic.Close to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.QuickFall, 0.75f), p(HapticPrimitive.LowTick, 0.45f, 30)),
                22, 210, 30, 0, 14, 135,
            ),
            Haptic.End to r(PredefinedFallback.HeavyClick, listOf(p(HapticPrimitive.Thud, 0.95f)), 28, 245),
            Haptic.No to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Thud, 0.9f),
                    p(HapticPrimitive.Thud, 0.9f, 34),
                    p(HapticPrimitive.Thud, 0.8f, 34),
                ),
                26, 245, 34, 0, 26, 245, 34, 0, 24, 220,
            ),
            Haptic.Arrive to r(
                PredefinedFallback.HeavyClick,
                listOf(
                    p(HapticPrimitive.LowTick, 0.4f),
                    p(HapticPrimitive.SlowRise, 0.65f, 40),
                    p(HapticPrimitive.Thud, 0.85f, 42),
                    p(HapticPrimitive.Thud, 1.0f, 44),
                ),
                18, 120, 40, 0, 22, 165, 42, 0, 26, 210, 44, 0, 34, 255,
            ),
        ),
    ),

    /** Liquid swells that rise and settle with no sharp edges. */
    Soft(
        mapOf(
            Haptic.Step to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.LowTick, 0.4f)),
                5, 70, 6, 140, 5, 75,
            ),
            Haptic.Arm to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.QuickRise, 0.7f)),
                7, 85, 8, 165, 9, 210, 7, 100,
            ),
            Haptic.Disarm to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.QuickFall, 0.45f)),
                7, 140, 6, 90, 5, 55,
            ),
            Haptic.Do to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.SlowRise, 0.75f)),
                7, 95, 9, 175, 10, 215, 8, 110,
            ),
            Haptic.On to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.LowTick, 0.45f), p(HapticPrimitive.QuickRise, 0.8f, 22)),
                6, 75, 8, 145, 22, 0, 7, 115, 10, 215, 7, 105,
            ),
            Haptic.Off to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.QuickFall, 0.75f), p(HapticPrimitive.LowTick, 0.35f, 22)),
                7, 110, 9, 205, 22, 0, 8, 135, 6, 65,
            ),
            Haptic.Lift to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.SlowRise, 0.8f)),
                8, 75, 10, 135, 12, 200, 7, 115,
            ),
            Haptic.Land to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.QuickFall, 0.85f)),
                8, 120, 12, 215, 10, 140, 7, 70,
            ),
            Haptic.Open to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.SlowRise, 0.6f), p(HapticPrimitive.QuickRise, 0.65f, 24)),
                8, 65, 10, 125, 24, 0, 10, 175, 8, 95,
            ),
            Haptic.Close to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.QuickFall, 0.65f), p(HapticPrimitive.LowTick, 0.35f, 24)),
                9, 165, 8, 105, 24, 0, 8, 110, 7, 55,
            ),
            Haptic.End to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.Thud, 0.65f)),
                6, 95, 10, 185, 8, 115, 6, 60,
            ),
            Haptic.No to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.QuickFall, 0.7f),
                    p(HapticPrimitive.QuickFall, 0.7f, 26),
                    p(HapticPrimitive.QuickFall, 0.6f, 26),
                ),
                7, 120, 9, 195, 7, 100, 26, 0, 7, 120, 9, 195, 7, 100, 26, 0, 7, 110, 8, 175, 6, 85,
            ),
            Haptic.Arrive to r(
                PredefinedFallback.Click,
                listOf(
                    p(HapticPrimitive.SlowRise, 0.45f),
                    p(HapticPrimitive.SlowRise, 0.7f, 35),
                    p(HapticPrimitive.QuickRise, 0.85f, 35),
                    p(HapticPrimitive.QuickFall, 0.55f, 35),
                ),
                18, 55, 22, 95, 26, 135, 30, 175, 34, 210, 28, 155, 24, 100, 20, 55,
            ),
        ),
    ),

    /** Mechanical watch-crown double-clicks with crisp tooth catch. */
    Dial(
        mapOf(
            Haptic.Step to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.Tick, 0.6f), p(HapticPrimitive.LowTick, 0.35f, 11)),
                5, 170, 11, 0, 4, 110,
            ),
            Haptic.Arm to r(
                PredefinedFallback.DoubleClick,
                listOf(p(HapticPrimitive.Click, 0.85f), p(HapticPrimitive.Tick, 0.55f, 12)),
                6, 225, 12, 0, 5, 155,
            ),
            Haptic.Disarm to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.LowTick, 0.5f), p(HapticPrimitive.LowTick, 0.35f, 12)),
                4, 140, 12, 0, 4, 95,
            ),
            Haptic.Do to r(
                PredefinedFallback.DoubleClick,
                listOf(p(HapticPrimitive.Click, 0.95f), p(HapticPrimitive.Tick, 0.65f, 13)),
                7, 250, 13, 0, 5, 170,
            ),
            Haptic.On to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Tick, 0.55f),
                    p(HapticPrimitive.Click, 0.95f, 28),
                    p(HapticPrimitive.Tick, 0.6f, 13),
                ),
                5, 150, 12, 0, 4, 105, 28, 0, 7, 255, 13, 0, 5, 175,
            ),
            Haptic.Off to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Click, 0.85f),
                    p(HapticPrimitive.Tick, 0.55f, 13),
                    p(HapticPrimitive.LowTick, 0.45f, 28),
                ),
                7, 240, 13, 0, 5, 160, 28, 0, 5, 135, 12, 0, 4, 90,
            ),
            Haptic.Lift to r(
                PredefinedFallback.DoubleClick,
                listOf(p(HapticPrimitive.Tick, 0.55f), p(HapticPrimitive.Click, 0.85f, 11)),
                5, 165, 11, 0, 6, 230, 12, 0, 4, 140,
            ),
            Haptic.Land to r(
                PredefinedFallback.HeavyClick,
                listOf(p(HapticPrimitive.Thud, 0.9f), p(HapticPrimitive.Tick, 0.65f, 14)),
                8, 255, 14, 0, 5, 185,
            ),
            Haptic.Open to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Tick, 0.5f),
                    p(HapticPrimitive.Click, 0.75f, 14),
                    p(HapticPrimitive.Tick, 0.45f, 14),
                ),
                5, 145, 14, 0, 6, 195, 14, 0, 5, 135,
            ),
            Haptic.Close to r(
                PredefinedFallback.Click,
                listOf(
                    p(HapticPrimitive.Click, 0.7f),
                    p(HapticPrimitive.Tick, 0.5f, 14),
                    p(HapticPrimitive.LowTick, 0.35f, 14),
                ),
                6, 195, 14, 0, 5, 145, 14, 0, 4, 100,
            ),
            Haptic.End to r(
                PredefinedFallback.DoubleClick,
                listOf(p(HapticPrimitive.Click, 0.85f), p(HapticPrimitive.Click, 0.85f, 10)),
                6, 230, 10, 0, 6, 230, 12, 0, 4, 135,
            ),
            Haptic.No to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Click, 0.85f),
                    p(HapticPrimitive.Click, 0.85f, 24),
                    p(HapticPrimitive.Click, 0.75f, 24),
                ),
                6, 235, 12, 0, 4, 150, 24, 0, 6, 235, 12, 0, 4, 150, 24, 0, 6, 215, 12, 0, 4, 130,
            ),
            Haptic.Arrive to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Tick, 0.4f),
                    p(HapticPrimitive.Tick, 0.6f, 36),
                    p(HapticPrimitive.Click, 0.8f, 36),
                    p(HapticPrimitive.Click, 1.0f, 36),
                ),
                5, 120, 14, 0, 4, 95, 32, 0, 6, 165, 14, 0, 4, 120, 32, 0, 6, 205, 14, 0, 5, 150, 32, 0, 8, 250,
            ),
        ),
    ),

    /** Elastic spring hits with decaying echoes (steps stay crisp and quick). */
    Bouncy(
        mapOf(
            Haptic.Step to r(PredefinedFallback.Tick, listOf(p(HapticPrimitive.Tick, 0.55f)), 6, 165),
            Haptic.Arm to r(
                PredefinedFallback.DoubleClick,
                listOf(p(HapticPrimitive.Click, 0.85f), p(HapticPrimitive.Tick, 0.45f, 34)),
                9, 235, 34, 0, 6, 130,
            ),
            Haptic.Disarm to r(
                PredefinedFallback.Tick,
                listOf(p(HapticPrimitive.LowTick, 0.55f), p(HapticPrimitive.LowTick, 0.3f, 28)),
                6, 155, 28, 0, 4, 85,
            ),
            Haptic.Do to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Click, 1.0f),
                    p(HapticPrimitive.Tick, 0.55f, 38),
                    p(HapticPrimitive.LowTick, 0.3f, 28),
                ),
                10, 255, 38, 0, 6, 140, 28, 0, 5, 85,
            ),
            Haptic.On to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Tick, 0.5f),
                    p(HapticPrimitive.Click, 1.0f, 24),
                    p(HapticPrimitive.Tick, 0.5f, 36),
                    p(HapticPrimitive.LowTick, 0.3f, 26),
                ),
                6, 150, 24, 0, 10, 255, 36, 0, 6, 135, 26, 0, 4, 80,
            ),
            Haptic.Off to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Click, 0.9f),
                    p(HapticPrimitive.Tick, 0.5f, 24),
                    p(HapticPrimitive.LowTick, 0.3f, 32),
                ),
                9, 240, 24, 0, 6, 135, 32, 0, 4, 80,
            ),
            Haptic.Lift to r(
                PredefinedFallback.Click,
                listOf(p(HapticPrimitive.QuickRise, 0.8f), p(HapticPrimitive.Tick, 0.45f, 32)),
                8, 215, 32, 0, 6, 135, 24, 0, 4, 80,
            ),
            Haptic.Land to r(
                PredefinedFallback.HeavyClick,
                listOf(
                    p(HapticPrimitive.Thud, 1.0f),
                    p(HapticPrimitive.Click, 0.6f, 36),
                    p(HapticPrimitive.LowTick, 0.35f, 28),
                ),
                11, 255, 36, 0, 7, 155, 28, 0, 5, 95,
            ),
            Haptic.Open to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Tick, 0.5f),
                    p(HapticPrimitive.QuickRise, 0.8f, 26),
                    p(HapticPrimitive.LowTick, 0.4f, 34),
                ),
                6, 145, 26, 0, 9, 215, 34, 0, 5, 115,
            ),
            Haptic.Close to r(
                PredefinedFallback.Click,
                listOf(
                    p(HapticPrimitive.QuickFall, 0.75f),
                    p(HapticPrimitive.LowTick, 0.4f, 26),
                    p(HapticPrimitive.LowTick, 0.25f, 26),
                ),
                8, 200, 26, 0, 5, 115, 26, 0, 4, 75,
            ),
            Haptic.End to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Thud, 0.85f),
                    p(HapticPrimitive.Tick, 0.55f, 26),
                    p(HapticPrimitive.LowTick, 0.35f, 22),
                ),
                9, 230, 26, 0, 6, 150, 22, 0, 4, 95,
            ),
            Haptic.No to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Click, 0.95f),
                    p(HapticPrimitive.Click, 0.95f, 26),
                    p(HapticPrimitive.Click, 0.8f, 26),
                    p(HapticPrimitive.LowTick, 0.4f, 24),
                ),
                9, 245, 26, 0, 9, 245, 26, 0, 8, 215, 24, 0, 5, 115,
            ),
            Haptic.Arrive to r(
                PredefinedFallback.DoubleClick,
                listOf(
                    p(HapticPrimitive.Tick, 0.4f),
                    p(HapticPrimitive.QuickRise, 0.65f, 34),
                    p(HapticPrimitive.Click, 0.95f, 34),
                    p(HapticPrimitive.Tick, 0.55f, 38),
                    p(HapticPrimitive.LowTick, 0.35f, 30),
                ),
                6, 115, 34, 0, 8, 165, 34, 0, 10, 245, 38, 0, 7, 150, 30, 0, 5, 95,
            ),
        ),
    );

    /** A wheel's notch is this profile's own step, a little firmer. */
    private val notch = recipes.getValue(Haptic.Step).firmer(NOTCH)

    /** The recipe for [haptic] in this profile. */
    fun recipe(haptic: Haptic): HapticRecipe = if (haptic == Haptic.Notch) notch else recipes.getValue(haptic)
}
