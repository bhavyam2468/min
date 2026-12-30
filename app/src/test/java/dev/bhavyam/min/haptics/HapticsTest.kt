package dev.bhavyam.min.haptics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticsTest {

    @Test
    fun everyHapticHasValidRecipeInEveryProfile() {
        assertEquals(5, HapticProfile.entries.size)
        assertEquals(14, Haptic.entries.size)

        for (profile in HapticProfile.entries) {
            for (haptic in Haptic.entries) {
                val recipe = profile.recipe(haptic)
                val label = "${profile.name}.${haptic.name}"

                assertTrue("$label must have non-empty even pulses", recipe.pulses.isNotEmpty() && recipe.pulses.size % 2 == 0)
                var hasMotor = false
                var prevZero = false
                var i = 0
                while (i < recipe.pulses.size) {
                    val ms = recipe.pulses[i]
                    val amp = recipe.pulses[i + 1]
                    assertTrue("$label pulse duration must be > 0, got $ms", ms > 0)
                    assertTrue("$label amplitude must be 0..255, got $amp", amp in 0..255)
                    if (amp > 0) hasMotor = true
                    assertTrue("$label has consecutive silent gaps", !(prevZero && amp == 0))
                    prevZero = amp == 0
                    i += 2
                }
                assertTrue("$label must energize motor at least once", hasMotor)
                assertTrue("$label must have primitives", recipe.primitives.isNotEmpty())
                assertEquals("$label first primitive must have 0 delay", 0, recipe.primitives.first().delayMs)
                for (step in recipe.primitives) {
                    assertTrue("$label primitive scale out of range: ${step.scale}", step.scale in 0.05f..1f)
                    assertTrue("$label primitive delay < 0: ${step.delayMs}", step.delayMs >= 0)
                }
            }
        }
    }

    @Test
    fun allFiveProfilesAreDistinct() {
        val profiles = HapticProfile.entries
        for (a in profiles.indices) {
            for (b in a + 1 until profiles.size) {
                val pa = profiles[a]
                val pb = profiles[b]
                var differences = 0
                for (haptic in Haptic.entries) {
                    val ra = pa.recipe(haptic)
                    val rb = pb.recipe(haptic)
                    if (!ra.pulses.contentEquals(rb.pulses)) differences++
                }
                assertEquals(
                    "${pa.name} and ${pb.name} should differ on every haptic",
                    Haptic.entries.size,
                    differences,
                )
            }
        }
    }

    @Test
    fun durationsStayWithinBounds() {
        for (profile in HapticProfile.entries) {
            val step = profile.recipe(Haptic.Step)
            assertTrue(
                "${profile.name}.Step motor time must be < 20ms, got ${step.motorDurationMs}ms",
                step.motorDurationMs < 20,
            )
            assertTrue(
                "${profile.name}.Step total time must be <= 30ms, got ${step.totalDurationMs}ms",
                step.totalDurationMs <= 30,
            )

            for (haptic in Haptic.entries) {
                val recipe = profile.recipe(haptic)
                if (haptic == Haptic.Arrive) {
                    assertTrue(
                        "${profile.name}.Arrive must stretch past 150ms, got ${recipe.totalDurationMs}ms",
                        recipe.totalDurationMs > 150,
                    )
                    assertTrue(
                        "${profile.name}.Arrive should finish within 300ms, got ${recipe.totalDurationMs}ms",
                        recipe.totalDurationMs <= 300,
                    )
                } else {
                    assertTrue(
                        "${profile.name}.${haptic.name} must stay <= 150ms, got ${recipe.totalDurationMs}ms",
                        recipe.totalDurationMs <= 150,
                    )
                }
            }
        }
    }

    @Test
    fun tierSelectionRespectsHardwareCapabilities() {
        val recipe = HapticProfile.Crisp.recipe(Haptic.On) // uses Tick + Click
        val allSupported = BooleanArray(HapticPrimitive.entries.size) { true }
        val noneSupported = BooleanArray(HapticPrimitive.entries.size) { false }
        val partialSupported = BooleanArray(HapticPrimitive.entries.size) { it == HapticPrimitive.Tick.ordinal }

        assertEquals(HapticTier.Primitives, selectTier(recipe, allSupported, hasAmplitudeControl = true))
        assertEquals(HapticTier.Primitives, selectTier(recipe, allSupported, hasAmplitudeControl = false))
        assertEquals(HapticTier.Waveform, selectTier(recipe, partialSupported, hasAmplitudeControl = true))
        assertEquals(HapticTier.Waveform, selectTier(recipe, noneSupported, hasAmplitudeControl = true))
        assertEquals(HapticTier.Predefined, selectTier(recipe, noneSupported, hasAmplitudeControl = false))
        assertEquals(HapticTier.Predefined, selectTier(recipe, partialSupported, hasAmplitudeControl = false))
    }

    @Test
    fun fastStepsDropAndLightenByRecipeDuration() {
        val gate = HapticGate()
        val crispStepMs = HapticProfile.Crisp.recipe(Haptic.Step).totalDurationMs.toLong() // 5ms -> minGap 22ms
        val dialStepMs = HapticProfile.Dial.recipe(Haptic.Step).totalDurationMs.toLong() // 20ms -> minGap 34ms

        // First Crisp step plays at full strength.
        assertEquals(1f, gate.decide(Haptic.Step, 1f, crispStepMs, 1000L), 0.001f)
        // Too soon (< 22ms): dropped.
        assertTrue(gate.decide(Haptic.Step, 1f, crispStepMs, 1015L) < 0f)
        // Rapid (30ms later, in 22..95ms): plays lightened.
        val rapid = gate.decide(Haptic.Step, 1f, crispStepMs, 1030L)
        assertTrue("rapid step should play lightened, got $rapid", rapid in HapticGate.RAPID_FLOOR..0.99f)
        // Slow (120ms later, >= 95ms): back to full strength.
        assertEquals(1f, gate.decide(Haptic.Step, 1f, crispStepMs, 1150L), 0.001f)

        // Longer Dial step requires a wider per-recipe minimum gap (20 + 14 = 34ms).
        gate.reset()
        assertEquals(1f, gate.decide(Haptic.Step, 1f, dialStepMs, 2000L), 0.001f)
        assertTrue("Dial step at 28ms should still drop", gate.decide(Haptic.Step, 1f, dialStepMs, 2028L) < 0f)
        assertTrue("Dial step at 35ms should play", gate.decide(Haptic.Step, 1f, dialStepMs, 2035L) > 0f)
    }

    @Test
    fun stepsNeverCutOffImportantHapticsAndImportantPreemptsStep() {
        val gate = HapticGate()
        val stepMs = HapticProfile.Crisp.recipe(Haptic.Step).totalDurationMs.toLong()
        val landMs = HapticProfile.Bouncy.recipe(Haptic.Land).totalDurationMs.toLong() // 87ms

        // Step plays, then Land arrives 5ms later: Land must preempt Step!
        assertEquals(1f, gate.decide(Haptic.Step, 1f, stepMs, 1000L), 0.001f)
        assertEquals(1f, gate.decide(Haptic.Land, 1f, landMs, 1005L), 0.001f)

        // Step arriving while Land is still running + settling (87 + 16 = 103ms) must be dropped.
        assertTrue(gate.decide(Haptic.Step, 1f, stepMs, 1050L) < 0f)
        assertTrue(gate.decide(Haptic.Step, 1f, stepMs, 1100L) < 0f)

        // Once Land finishes and settles, Step plays again cleanly.
        assertTrue(gate.decide(Haptic.Step, 1f, stepMs, 1120L) > 0f)
    }

    @Test
    fun priorityGuardsPreventDoubleFireWithoutBlockingReversals() {
        val gate = HapticGate()
        val liftMs = HapticProfile.Crisp.recipe(Haptic.Lift).totalDurationMs.toLong()
        val openMs = HapticProfile.Crisp.recipe(Haptic.Open).totalDurationMs.toLong()
        val armMs = HapticProfile.Deep.recipe(Haptic.Arm).totalDurationMs.toLong()
        val disarmMs = HapticProfile.Deep.recipe(Haptic.Disarm).totalDurationMs.toLong()

        // Lift + Open on the same instant (e.g. long-press opening a menu): Open does not stomp Lift.
        assertEquals(1f, gate.decide(Haptic.Lift, 1f, liftMs, 500L), 0.001f)
        assertTrue(gate.decide(Haptic.Open, 1f, openMs, 500L) < 0f)

        // Exact duplicate Do on the same frame is deduplicated.
        gate.reset()
        assertEquals(1f, gate.decide(Haptic.Do, 1f, 10L, 600L), 0.001f)
        assertTrue(gate.decide(Haptic.Do, 1f, 10L, 605L) < 0f)

        // Arm immediately followed by Disarm (user reversed pull) still plays.
        gate.reset()
        assertEquals(1f, gate.decide(Haptic.Arm, 1f, armMs, 700L), 0.001f)
        assertNotEquals(HapticGate.DROP, gate.decide(Haptic.Disarm, 1f, disarmMs, 712L), 0.001f)
    }

    @Test
    fun aNotchIsTheProfilesOwnStepALittleFirmer() {
        for (profile in HapticProfile.entries) {
            val step = profile.recipe(Haptic.Step)
            val notch = profile.recipe(Haptic.Notch)
            assertEquals(step.totalDurationMs, notch.totalDurationMs)
            for (i in 1 until step.pulses.size step 2) assertTrue(notch.pulses[i] in step.pulses[i]..255)
            assertTrue(notch.pulses[1] > step.pulses[1])
        }
    }
}
