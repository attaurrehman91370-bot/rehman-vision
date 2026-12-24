package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionExportPlanBuilderTest {
    @Test fun emptyAndSingleSegmentExportsCreateNoPhantomTransition() {
        val empty = TransitionExportPlanBuilder.plan(emptyList())
        assertTrue(empty.mainSegments.isEmpty())
        assertTrue(empty.overlaySegments.isEmpty())
        assertTrue(empty.transitions.isEmpty())
        assertEquals(0L, empty.totalDurationMs)

        val single = TransitionExportPlanBuilder.plan(
            listOf(TransitionExportPlanBuilder.Segment(1_250L, "Fade", 900L))
        )
        assertEquals(1, single.mainSegments.size)
        assertTrue(single.overlaySegments.isEmpty())
        assertTrue(single.transitions.isEmpty())
        assertEquals(1_250L, single.totalDurationMs)
    }

    @Test fun importedVideoBoundariesUseEachIncomingTransitionAndDuration() {
        val plan = TransitionExportPlanBuilder.plan(
            listOf(
                TransitionExportPlanBuilder.Segment(5_000L, "None", 250L),
                TransitionExportPlanBuilder.Segment(4_000L, "Fade", 500L),
                TransitionExportPlanBuilder.Segment(6_000L, "Slide", 750L)
            )
        )

        assertEquals(listOf(TransitionCatalog.find("Fade")!!.name, TransitionCatalog.find("Slide")!!.name), plan.transitions.map { it.name })
        assertEquals(listOf(500L, 750L), plan.transitions.map { it.durationMs })
        assertEquals(listOf(0, 1), plan.transitions.map { it.boundaryIndex })
        assertEquals(13_750L, plan.totalDurationMs)
    }

    @Test fun manualSplitBoundariesArePlannedInTheSameOrderedSegmentStream() {
        val plan = TransitionExportPlanBuilder.plan(
            listOf(
                TransitionExportPlanBuilder.Segment(2_000L, "None", 250L),
                TransitionExportPlanBuilder.Segment(1_500L, "Zoom", 300L),
                TransitionExportPlanBuilder.Segment(2_500L, "Flash", 400L)
            )
        )

        assertEquals(listOf(TransitionCatalog.find("Zoom")!!.name, TransitionCatalog.find("Flash")!!.name), plan.transitions.map { it.name })
        assertEquals(listOf(300L, 400L), plan.transitions.map { it.durationMs })
        assertTrue(plan.transitions.zipWithNext().all { (left, right) -> left.endMs <= right.startMs })
    }

    @Test fun shortImportedClipsClampEachIncomingTransitionWithoutBreakingBoundaryOrder() {
        val plan = TransitionExportPlanBuilder.plan(
            listOf(
                TransitionExportPlanBuilder.Segment(1_000L, "None", 250L),
                TransitionExportPlanBuilder.Segment(200L, "Fade", 1_000L),
                TransitionExportPlanBuilder.Segment(1_200L, "Zoom", 500L)
            )
        )

        assertEquals(listOf(100L, 100L), plan.transitions.map { it.durationMs })
        assertTrue(plan.transitions.zipWithNext().all { (left, right) -> left.endMs <= right.startMs })
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidImportedSegmentDurationIsRejected() {
        TransitionExportPlanBuilder.plan(
            listOf(TransitionExportPlanBuilder.Segment(0L, "None", 250L))
        )
    }
}
