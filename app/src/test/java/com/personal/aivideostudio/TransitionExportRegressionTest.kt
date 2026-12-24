package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cross-policy regression covering export timing, frame checkpoints and MP4 validation. */
class TransitionExportRegressionTest {
    @Test
    fun plannedTransitionFramesAndRenderedMp4KeepTheSameExportDuration() {
        val plan = TransitionExportPlanBuilder.plan(
            listOf(
                TransitionExportPlanBuilder.Segment(5_000L, "None", 250L),
                TransitionExportPlanBuilder.Segment(4_000L, "Fade", 1_000L)
            )
        )

        assertEquals(8_000L, plan.totalDurationMs)
        assertEquals(1_000L, plan.transitions.single().durationMs)

        val checkpoints = TransitionTimelinePlanner.transitionBoundarySampleTimesMs(plan.transitions)
        assertEquals(listOf(4_000L, 4_500L, 4_999L), checkpoints)

        val verification = RenderedMp4VerificationPolicy.verify(
            tracks = listOf(
                RenderedMp4VerificationPolicy.Track("video/avc", 8_000_000L, 1920, 1080),
                RenderedMp4VerificationPolicy.Track("audio/mp4a-latm", 8_000_000L)
            ),
            fallbackVideoDurationMs = 8_000L,
            expectedVideoDurationMs = plan.totalDurationMs,
            expectedWidth = 1920,
            expectedHeight = 1080,
            expectAudioTrack = true,
            minimumAudioDurationMs = plan.totalDurationMs,
            verifyContinuousAudioSync = true
        )

        assertNull(verification.failure)
        assertEquals(plan.totalDurationMs, verification.videoDurationMs)
    }

    @Test
    fun transitionExportStillHandlesZeroAndOneBoundaryWithoutOverlayFrames() {
        val empty = TransitionExportPlanBuilder.plan(emptyList())
        val single = TransitionExportPlanBuilder.plan(
            listOf(TransitionExportPlanBuilder.Segment(750L, "Fade", 250L))
        )

        assertTrue(empty.overlaySegments.isEmpty())
        assertTrue(empty.transitions.isEmpty())
        assertTrue(single.overlaySegments.isEmpty())
        assertTrue(single.transitions.isEmpty())
        assertEquals(750L, single.totalDurationMs)
    }
}
