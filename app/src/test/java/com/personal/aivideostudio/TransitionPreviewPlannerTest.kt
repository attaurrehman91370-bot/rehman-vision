package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransitionPreviewPlannerTest {
    @Test fun splitOverlapUsesSameDurationForOutgoingAndIncomingFrames() {
        val plan = TransitionPreviewPlanner.plan(0L, 5_000L, 10_000L, 1f, 250L)!!
        assertEquals(250L, plan.durationMs)
        assertEquals(250L, plan.sourceSpanMs)
        assertEquals(4_750L, plan.transitionStartSourceMs)
        assertEquals(5_000L, plan.incomingStartSourceMs)
        assertEquals(0f, TransitionPreviewPlanner.progressAtSourceTime(plan, 4_750L), 0f)
        assertEquals(0.5f, TransitionPreviewPlanner.progressAtSourceTime(plan, 4_875L), 0.001f)
        assertEquals(1f, TransitionPreviewPlanner.progressAtSourceTime(plan, 5_000L), 0f)
    }

    @Test fun overlapIsClampedByBothSidesOfShortSplit() {
        val plan = TransitionPreviewPlanner.plan(0L, 400L, 1_000L, 1f, 1_000L)!!
        assertEquals(200L, plan.durationMs)
    }

    @Test fun playbackSpeedConvertsOutputDurationToSourceSpan() {
        val plan = TransitionPreviewPlanner.plan(0L, 4_000L, 8_000L, 2f, 250L)!!
        assertEquals(250L, plan.durationMs)
        assertEquals(500L, plan.sourceSpanMs)
        assertEquals(3_500L, plan.transitionStartSourceMs)
    }

    @Test fun splitOverlapUsesIntegratedSpeedCurveTiming() {
        val plan = TransitionPreviewPlanner.plan(0L, 5_000L, 10_000L, 1f, 250L, "Montage")!!
        assertEquals(250L, plan.durationMs)
        assertEquals(
            250L,
            TransitionSpeedTimeline.outputDurationMs(
                plan.transitionStartSourceMs, 5_000L, 1f, "Montage"
            )
        )
    }

    @Test fun invalidOrUntransitionableBoundariesReturnNull() {
        assertNull(TransitionPreviewPlanner.plan(100L, 100L, 500L, 1f, 250L))
        assertNull(TransitionPreviewPlanner.plan(0L, 100L, 200L, 0f, 250L))
        assertNull(TransitionPreviewPlanner.plan(0L, 1L, 2L, 1f, 250L))
    }

    @Test fun requestedDurationIsBounded() {
        val plan = TransitionPreviewPlanner.plan(0L, 5_000L, 10_000L, 1f, 50_000L)!!
        assertEquals(2_500L, plan.durationMs)
    }
}
