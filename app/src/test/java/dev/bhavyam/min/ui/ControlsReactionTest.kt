package dev.bhavyam.min.ui

import dev.bhavyam.min.ui.common.LevelView
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.search.ChecklistView
import dev.bhavyam.min.ui.search.ResultList
import dev.bhavyam.min.ui.search.ResultRow
import dev.bhavyam.min.ui.search.WaysView
import dev.bhavyam.min.ui.settings.SwitchView
import dev.bhavyam.min.ui.viewer.PhotoViewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlsReactionTest {

    // ------------------------------------------------------------------ PressDrawable

    @Test fun pressHotspotDistanceReachesFurthestCorner() {
        val center = PressDrawable.furthestCorner(50f, 20f, 0f, 0f, 100f, 40f)
        val corner = PressDrawable.furthestCorner(0f, 0f, 0f, 0f, 100f, 40f)
        assertTrue("corner press must cover a larger radius than center press", corner > center)
        assertEquals(107.703f, corner, 0.01f)
    }

    @Test fun pressSpreadStartsVisibleForQuickTapsAndFillsAtRest() {
        val maxCorner = 120f
        val start = PressDrawable.spreadRadius(maxCorner, 0f)
        val full = PressDrawable.spreadRadius(maxCorner, 1f)
        assertTrue("quick tap must start with a visible pool under finger", start > 0f && start < maxCorner)
        assertTrue("full spread must reach past the furthest corner for an even fill", full > maxCorner)
        assertEquals(0f, PressDrawable.spreadRadius(0f, 1f), 0.0001f)
    }

    // ------------------------------------------------------------------ LevelView

    @Test fun levelOvershootIsZeroBetweenEndsAndSignedPastThem() {
        assertEquals(0f, LevelView.overshootOf(0f, 300f), 0.0001f)
        assertEquals(0f, LevelView.overshootOf(150f, 300f), 0.0001f)
        assertEquals(0f, LevelView.overshootOf(300f, 300f), 0.0001f)
        assertEquals(-40f, LevelView.overshootOf(-40f, 300f), 0.0001f)
        assertEquals(55f, LevelView.overshootOf(355f, 300f), 0.0001f)
    }

    @Test fun levelLiquidLeanFollowsDirectionIsBoundedAndTapersAtEnds() {
        val right = LevelView.leanForSpeed(1.5f, 300f)
        val left = LevelView.leanForSpeed(-1.5f, 300f)
        assertTrue(right > 0f && right < 1f)
        assertEquals(-right, left, 0.0001f)
        assertEquals(0f, LevelView.leanForSpeed(0f, 300f), 0.0001f)

        val midPx = LevelView.liquidLeanPx(1f, 0.5f, 10f)
        val end0 = LevelView.liquidLeanPx(1f, 0f, 10f)
        val end1 = LevelView.liquidLeanPx(1f, 1f, 10f)
        assertEquals(10f, midPx, 0.0001f)
        assertEquals(0f, end0, 0.0001f)
        assertEquals(0f, end1, 0.0001f)
    }

    @Test fun levelStepStrengthScalesMonotonicallyWithLevel() {
        val low = LevelView.stepStrength(0f)
        val mid = LevelView.stepStrength(0.5f)
        val high = LevelView.stepStrength(1f)
        assertTrue(low > 0f && low < mid)
        assertTrue(mid < high)
        assertEquals(1f, high, 0.0001f)
    }

    // ------------------------------------------------------------------ SwitchView

    @Test fun switchThumbWidensOnPressAndDuringFlight() {
        val rest = SwitchView.thumbStretch(0f, 0f)
        val pressed = SwitchView.thumbStretch(1f, 0f)
        val flying = SwitchView.thumbStretch(0f, 12f)
        assertEquals(0f, rest, 0.0001f)
        assertTrue(pressed > 0.15f)
        assertTrue(flying > 0.10f)
    }

    @Test fun switchSlideTargetHonoursMidpointAndFlicks() {
        assertTrue(SwitchView.resolveSlideTarget(0.6f, 0f, wasChecked = false))
        assertFalse(SwitchView.resolveSlideTarget(0.4f, 0f, wasChecked = true))
        // Fast flick right commits ON even before crossing midpoint.
        assertTrue(SwitchView.resolveSlideTarget(0.25f, 6f, wasChecked = false))
        // Fast flick left commits OFF even before crossing midpoint.
        assertFalse(SwitchView.resolveSlideTarget(0.75f, -6f, wasChecked = true))
    }

    @Test fun switchLandingThresholdTriggersNearTargetOnly() {
        assertTrue(SwitchView.isNearTarget(0.92f, 1f))
        assertFalse(SwitchView.isNearTarget(0.5f, 1f))
        assertTrue(SwitchView.isNearTarget(0.08f, 0f))
        assertFalse(SwitchView.isNearTarget(0.4f, 0f))
    }

    // ------------------------------------------------------------------ WaysView

    @Test fun waysHighlightStretchIsSymmetricAndZeroAtRest() {
        assertEquals(0f, WaysView.stretchForVelocity(0f), 0.0001f)
        val slow = WaysView.stretchForVelocity(2f)
        val fast = WaysView.stretchForVelocity(15f)
        assertTrue(slow > 0f && fast > slow && fast < 1f)
        assertEquals(-fast, WaysView.stretchForVelocity(-15f), 0.0001f)
    }

    // ------------------------------------------------------------------ ChecklistView

    @Test fun checklistPhasesSequenceFillCheckAndStrikeCleanlyAndReverse() {
        assertEquals(0f, ChecklistView.fillPhase(0f), 0.0001f)
        assertEquals(0f, ChecklistView.checkPhase(0f), 0.0001f)
        assertEquals(0f, ChecklistView.strikePhase(0f), 0.0001f)

        // Early in the tick: box is already filling while check hasn't started yet.
        assertTrue(ChecklistView.fillPhase(0.2f) > 0.25f)
        assertEquals(0f, ChecklistView.checkPhase(0.2f), 0.0001f)

        // Mid tick: box is filled, check and strikethrough are mid-draw.
        assertEquals(1f, ChecklistView.fillPhase(0.7f), 0.0001f)
        assertTrue(ChecklistView.checkPhase(0.7f) in 0.4f..0.8f)
        assertTrue(ChecklistView.strikePhase(0.7f) in 0.5f..0.8f)

        // Settled ticked: everything is complete.
        assertEquals(1f, ChecklistView.fillPhase(1f), 0.0001f)
        assertEquals(1f, ChecklistView.checkPhase(1f), 0.0001f)
        assertEquals(1f, ChecklistView.strikePhase(1f), 0.0001f)
    }

    // ------------------------------------------------------------------ ResultRow & ResultList

    @Test fun resultRowTransformChannelsComposeWithoutClobbering() {
        val rest = ResultRow.composeScale(1f, 0f, 0.015f, 0f, 0, 0f)
        assertEquals(1f, rest, 0.0001f)

        val pressed = ResultRow.composeScale(1f, 1f, 0.015f, 0f, 0, 0f)
        assertTrue("pressed row must give slightly", pressed < 1f && pressed > 0.96f)

        val lifted = ResultRow.composeScale(1f, 0f, 0.015f, 1f, 0, 0f)
        assertTrue("held row must lift slightly", lifted > 1f)

        val chosen = ResultRow.composeScale(1f, 0f, 0.015f, 0f, 1, 1f)
        val sibling = ResultRow.composeScale(1f, 0f, 0.015f, 0f, -1, 1f)
        assertTrue("chosen row comes forward", chosen > 1f)
        assertTrue("sibling rows step back", sibling < 1f)

        // Glide scale multiplies cleanly with press give.
        val composed = ResultRow.composeScale(0.96f, 1f, 0.02f, 0f, 0, 0f)
        assertEquals(0.96f * 0.98f, composed, 0.0001f)

        assertEquals(1f, ResultRow.composeAlpha(1f, 1, 1f), 0.0001f)
        assertTrue(ResultRow.composeAlpha(1f, -1, 1f) < 0.6f)
    }

    @Test fun resultListStaggerDelaysLaterUnfoldingRows() {
        val first = ResultList.stagger(0.3f, 0)
        val third = ResultList.stagger(0.3f, 3)
        assertTrue("row closest to label unfolds ahead of later rows", first > third)
        assertEquals(1f, ResultList.stagger(1f, 5), 0.0001f)
        assertEquals(0f, ResultList.stagger(0f, 5), 0.0001f)
    }

    // ------------------------------------------------------------------ PhotoViewer

    @Test fun photoViewerFitsAspectRatioAndInterpolatesFromOrigin() {
        val fit = FloatArray(4)
        PhotoViewer.fittedBounds(1000f, 2000f, 400f, 200f, fit)
        // 2:1 landscape photo in 1000x2000 portrait screen -> 1000x500 centered at y = 750..1250
        assertEquals(0f, fit[0], 0.01f)
        assertEquals(750f, fit[1], 0.01f)
        assertEquals(1000f, fit[2], 0.01f)
        assertEquals(1250f, fit[3], 0.01f)

        val origin = floatArrayOf(100f, 1400f, 500f, 1600f)
        val mid = FloatArray(4)
        PhotoViewer.lerpBounds(origin, fit, 0f, mid)
        assertEquals(100f, mid[0], 0.01f)
        assertEquals(1400f, mid[1], 0.01f)

        PhotoViewer.lerpBounds(origin, fit, 1f, mid)
        assertEquals(0f, mid[0], 0.01f)
        assertEquals(750f, mid[1], 0.01f)
    }

    @Test fun photoViewerZoomAndPanRubberBandPastLimits() {
        assertEquals(2.5f, PhotoViewer.rubberBandZoom(2.5f), 0.0001f)
        val under = PhotoViewer.rubberBandZoom(0.5f)
        assertTrue("under-zoom resists rather than collapsing", under > 0.79f && under < 1f)
        val over = PhotoViewer.rubberBandZoom(8f)
        assertTrue("over-zoom resists past max", over > 4f && over < 4.8f)

        assertEquals(50f, PhotoViewer.applyPanStep(30f, 20f, 100f, 200f), 0.0001f)
        val pastEdge = PhotoViewer.applyPanStep(100f, 80f, 100f, 200f)
        assertTrue("pan past edge rubber-bands", pastEdge > 100f && pastEdge < 180f)
    }
}
