package dev.bhavyam.min.ui.home

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeReactivityTest {

    @Test fun neighborPushPartsAwayAndDecaysWithDistance() {
        val maxPush = 15f
        assertEquals(0f, GroupView.neighborPush(2, 2, maxPush), 0.001f)
        val above1 = GroupView.neighborPush(1, 2, maxPush)
        val above2 = GroupView.neighborPush(0, 2, maxPush)
        val below1 = GroupView.neighborPush(3, 2, maxPush)
        val below2 = GroupView.neighborPush(4, 2, maxPush)

        assertTrue(above1 < 0f && above2 < 0f)
        assertTrue(below1 > 0f && below2 > 0f)
        assertEquals(-above1, below1, 0.001f)
        assertTrue("nearest neighbour moves more than farther one", abs(above1) > abs(above2))
        assertTrue("nearest neighbour moves more than farther one", abs(below1) > abs(below2))
    }

    @Test fun rowNudgeFollowsAnchorColumn() {
        assertEquals(6f, GroupView.rowNudgeX(0, 6f), 0.001f)
        assertEquals(0f, GroupView.rowNudgeX(1, 6f), 0.001f)
        assertEquals(-6f, GroupView.rowNudgeX(2, 6f), 0.001f)
    }

    @Test fun landingNudgeImpulseTargetsNearestRowsOnly() {
        val base = 900f
        assertEquals(0f, GroupView.landingNudgeVelocity(2, 2, base), 0.001f)
        assertEquals(-900f, GroupView.landingNudgeVelocity(1, 2, base), 0.001f)
        assertEquals(900f, GroupView.landingNudgeVelocity(3, 2, base), 0.001f)
        assertEquals(450f, GroupView.landingNudgeVelocity(4, 2, base), 0.001f)
        assertEquals(0f, GroupView.landingNudgeVelocity(6, 2, base), 0.001f)
    }

    @Test fun arrivalShareCascadesRowsTopToBottom() {
        assertEquals(0.4f, GroupView.arrivalShare(0.4f, 0, 1), 0.001f)
        for (i in 0 until 5) {
            assertEquals(0f, GroupView.arrivalShare(0f, i, 5), 0.001f)
            assertEquals(1f, GroupView.arrivalShare(1f, i, 5), 0.001f)
        }
        val top = GroupView.arrivalShare(0.5f, 0, 5)
        val mid = GroupView.arrivalShare(0.5f, 2, 5)
        val bottom = GroupView.arrivalShare(0.5f, 4, 5)
        assertTrue(top > mid && mid > bottom)
    }

    @Test fun carryHangAndVelocityLeanHavePhysicalSignAndBounds() {
        assertEquals(0f, CarryLayer.hangDegrees(50f, 100f), 0.001f)
        assertTrue("holding left end droops right side (+deg)", CarryLayer.hangDegrees(10f, 100f) > 0f)
        assertTrue("holding right end droops left side (-deg)", CarryLayer.hangDegrees(90f, 100f) < 0f)
        assertEquals(0f, CarryLayer.hangDegrees(10f, 0f), 0.001f)

        assertEquals(0f, CarryLayer.leanDegrees(0f, 3f, 25f, 50f), 0.001f)
        val slowRight = CarryLayer.leanDegrees(600f, 3f, 25f, 50f)
        val fastRight = CarryLayer.leanDegrees(6000f, 3f, 25f, 50f)
        val fastLeft = CarryLayer.leanDegrees(-6000f, 3f, 25f, 50f)
        assertTrue(slowRight > 0f && fastRight > slowRight)
        assertEquals(-fastRight, fastLeft, 0.001f)
        assertTrue("lean stays smoothly bounded", abs(CarryLayer.leanDegrees(100_000f, 3f, 0f, 50f)) <= 11f)

        val heldTop = CarryLayer.leanDegrees(2000f, 3f, 5f, 50f)
        val heldBottom = CarryLayer.leanDegrees(2000f, 3f, 45f, 50f)
        assertTrue("holding higher swings more", heldTop > heldBottom)
    }

    @Test fun blockArrivalScaleAndRiseMatchEndpoints() {
        assertTrue(BlockMotion.arrivalScale(0f) < 1f)
        assertEquals(1f, BlockMotion.arrivalScale(1f), 0.0001f)
        assertTrue(BlockMotion.arrivalScale(1.05f) > 1f)
        assertEquals(84f, BlockMotion.arrivalRise(0f, 84f), 0.001f)
        assertEquals(0f, BlockMotion.arrivalRise(1f, 84f), 0.001f)
    }
}
