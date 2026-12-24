package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionTimelinePlannerTest {
    @Test fun shortImageDurationNeverCollapsesToZeroAtMaximumSpeed() {
        assertEquals(1L, TransitionTimelinePlanner.imageOutputDurationMs(1L, 8f))
        assertEquals(1L, TransitionTimelinePlanner.imageOutputDurationMs(7L, 8f))
        assertEquals(2L, TransitionTimelinePlanner.imageOutputDurationMs(16L, 8f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidImageSourceDuration() {
        TransitionTimelinePlanner.imageOutputDurationMs(0L, 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidImagePlaybackSpeed() {
        TransitionTimelinePlanner.imageOutputDurationMs(100L, Float.NaN)
    }

    @Test fun emptyTimelineProducesEmptyPlan() {
        val plan = TransitionTimelinePlanner.plan(emptyList(), emptyList())
        assertTrue(plan.mainSegments.isEmpty())
        assertTrue(plan.overlaySegments.isEmpty())
        assertEquals(0L, plan.totalDurationMs)
    }

    @Test fun missingTransitionsAddsFadeFallbackAtEveryBoundary() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(1_000),
                TransitionTimelinePlanner.ClipTiming(2_000)
            ),
            emptyList()
        )
        assertEquals(2_750L, plan.totalDurationMs)
        assertEquals(listOf(0L, 750L), plan.clipTimelineStartsMs)
        assertEquals(1, plan.overlaySegments.size)
        assertEquals("Fade", plan.transitions.single().name)
        assertEquals(250L, plan.transitions.single().durationMs)
        assertEquals(250L, plan.mainSegments[1].sourceStartMs)
        assertEquals(1_000L, plan.mainSegments[1].timelineStartMs)
    }

    @Test fun twoClipsCreateAlignedIncomingOverlayAndReduceDuration() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(5_000),
                TransitionTimelinePlanner.ClipTiming(4_000)
            ),
            listOf(TransitionTimelinePlanner.TransitionRequest("Dissolve", 1_000))
        )
        assertEquals(8_000L, plan.totalDurationMs)
        assertEquals(4_000L, plan.clipTimelineStartsMs[1])
        assertEquals(1_000L, plan.mainSegments[1].sourceStartMs)
        assertEquals(5_000L, plan.mainSegments[1].timelineStartMs)
        assertEquals(0L, plan.overlaySegments.single().sourceStartMs)
        assertEquals(4_000L, plan.overlaySegments.single().timelineStartMs)
        assertEquals(TransitionCatalog.find("Dissolve")!!.name, plan.transitions.single().name)
        assertEquals(1_000L, plan.transitions.single().durationMs)
    }

    @Test fun adjacentTransitionsDoNotOverlapInsideMiddleClip() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(4_000),
                TransitionTimelinePlanner.ClipTiming(4_000),
                TransitionTimelinePlanner.ClipTiming(4_000)
            ),
            listOf(
                TransitionTimelinePlanner.TransitionRequest("Fade", 3_000),
                TransitionTimelinePlanner.TransitionRequest("Slide", 3_000)
            )
        )
        assertEquals(2_000L, plan.transitions[0].durationMs)
        assertEquals(2_000L, plan.transitions[1].durationMs)
        assertTrue(plan.transitions[0].endMs <= plan.transitions[1].startMs)
        assertEquals(8_000L, plan.totalDurationMs)
        assertEquals(2_000L, plan.mainSegments[1].sourceStartMs)
        assertEquals(2_000L, plan.mainSegments[1].durationMs)
    }

    @Test fun eachBoundaryKeepsItsOwnRequestedDuration() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(2_000L),
                TransitionTimelinePlanner.ClipTiming(2_000L),
                TransitionTimelinePlanner.ClipTiming(2_000L)
            ),
            listOf(
                TransitionTimelinePlanner.TransitionRequest("Fade", 100L),
                TransitionTimelinePlanner.TransitionRequest("Zoom", 400L)
            )
        )

        assertEquals(listOf(100L, 400L), plan.transitions.map { it.durationMs })
        assertEquals(listOf(TransitionCatalog.find("Fade")!!.name, TransitionCatalog.find("Zoom")!!.name), plan.transitions.map { it.name })
        assertEquals(listOf(0L, 1_900L, 3_500L), plan.clipTimelineStartsMs)
        assertEquals(5_500L, plan.totalDurationMs)
    }

    @Test fun shortClipsClampOverlapToHalfOfShortestAdjacentClip() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(900),
                TransitionTimelinePlanner.ClipTiming(300)
            ),
            listOf(TransitionTimelinePlanner.TransitionRequest("Zoom", 5_000)),
            maxOverlapMs = 3_000
        )
        assertEquals(150L, plan.transitions.single().durationMs)
        assertEquals(1_050L, plan.totalDurationMs)
    }

    @Test fun negativeOrMissingTransitionDurationUsesFadeFallback() {
        val clips = listOf(
            TransitionTimelinePlanner.ClipTiming(1_000),
            TransitionTimelinePlanner.ClipTiming(1_000),
            TransitionTimelinePlanner.ClipTiming(1_000)
        )
        val plan = TransitionTimelinePlanner.plan(
            clips,
            listOf(
                TransitionTimelinePlanner.TransitionRequest("None", -200)
            )
        )
        assertEquals(2, plan.transitions.size)
        assertEquals(listOf("Fade", "Fade"), plan.transitions.map { it.name })
        assertEquals(listOf(250L, 250L), plan.transitions.map { it.durationMs })
        assertEquals(2_500L, plan.totalDurationMs)
    }

    @Test fun unsupportedTransitionNamesUseFadeFallback() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(TransitionTimelinePlanner.ClipTiming(1_000), TransitionTimelinePlanner.ClipTiming(1_000)),
            listOf(TransitionTimelinePlanner.TransitionRequest("None", 300))
        )
        assertEquals("Fade", plan.transitions.single().name)
    }
    @Test fun missingBoundaryRequestUsesFadeFallback() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(1_000),
                TransitionTimelinePlanner.ClipTiming(1_000)
            ),
            emptyList()
        )
        assertEquals(1, plan.transitions.size)
        assertEquals("Fade", plan.transitions.single().name)
        assertEquals(250L, plan.transitions.single().durationMs)
        assertEquals(1, plan.overlaySegments.size)
    }

    @Test fun mixedClipDurationsKeepMainTrackAndCompositionDurationsEqual() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(1_200),
                TransitionTimelinePlanner.ClipTiming(2_700),
                TransitionTimelinePlanner.ClipTiming(800)
            ),
            listOf(
                TransitionTimelinePlanner.TransitionRequest("Fade", 500),
                TransitionTimelinePlanner.TransitionRequest("Flash", 400)
            )
        )
        assertEquals(plan.totalDurationMs, plan.mainSegments.last().timelineEndMs)
        assertEquals(3_800L, plan.totalDurationMs)
        assertEquals(listOf(0L, 700L, 3_000L), plan.clipTimelineStartsMs)
    }


    @Test fun oneHundredClipsKeepCumulativeTimingAndAdjacentWindowsValid() {
        val clips = List(100) { TransitionTimelinePlanner.ClipTiming(1_000L) }
        val requests = List(99) { TransitionTimelinePlanner.TransitionRequest("Fade", 100L) }

        val plan = TransitionTimelinePlanner.plan(clips, requests)

        assertEquals(90_100L, plan.totalDurationMs)
        assertEquals(100, plan.mainSegments.size)
        assertEquals(99, plan.overlaySegments.size)
        assertEquals(99, plan.transitions.size)
        assertEquals(900L, plan.clipTimelineStartsMs[1])
        assertEquals(89_100L, plan.clipTimelineStartsMs.last())
        assertTrue(plan.transitions.zipWithNext().all { (left, right) ->
            left.endMs <= right.startMs
        })
        assertEquals(plan.totalDurationMs, plan.mainSegments.last().timelineEndMs)
    }

    @Test fun supportsMoreThanOneHundredClipsWithoutArtificialLimit() {
        val clips = List(1_001) { TransitionTimelinePlanner.ClipTiming(1_000L) }
        val requests = List(1_000) { TransitionTimelinePlanner.TransitionRequest("Dissolve", 100L) }

        val plan = TransitionTimelinePlanner.plan(clips, requests)

        assertEquals(901_000L, plan.totalDurationMs)
        assertEquals(1_001, plan.mainSegments.size)
        assertEquals(1_000, plan.overlaySegments.size)
        assertEquals(1_000, plan.transitions.size)
        assertEquals(900L, plan.clipTimelineStartsMs[1])
        assertEquals(900_000L, plan.clipTimelineStartsMs.last())
        assertEquals(plan.totalDurationMs, plan.mainSegments.last().timelineEndMs)
    }

    @Test fun transitionBoundarySamplesCoverStartMidpointAndLastMillisecond() {
        val samples = TransitionTimelinePlanner.transitionBoundarySampleTimesMs(
            listOf(
                TransitionTimelinePlanner.TransitionWindow(0, "Fade", 900L, 1_000L),
                TransitionTimelinePlanner.TransitionWindow(1, "Zoom", 1_500L, 1_901L)
            )
        )

        assertEquals(listOf(900L, 950L, 999L, 1_500L, 1_700L, 1_900L), samples)
    }

    @Test fun transitionBoundarySamplesAreDistinctSortedAndEmptySafe() {
        val duplicateWindow = TransitionTimelinePlanner.TransitionWindow(0, "Fade", 100L, 102L)
        assertEquals(
            listOf(100L, 101L),
            TransitionTimelinePlanner.transitionBoundarySampleTimesMs(
                listOf(duplicateWindow, duplicateWindow)
            )
        )
        assertTrue(TransitionTimelinePlanner.transitionBoundarySampleTimesMs(emptyList()).isEmpty())
    }

    @Test fun convertsMillisecondsToMedia3MicrosecondsSafely() {
        assertEquals(1_500_000L, TransitionTimelinePlanner.millisecondsToMicroseconds(1_500L))
        assertEquals(0L, TransitionTimelinePlanner.millisecondsToMicroseconds(0L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeMedia3TimelineTime() {
        TransitionTimelinePlanner.millisecondsToMicroseconds(-1L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMedia3MicrosecondConversionOverflow() {
        TransitionTimelinePlanner.millisecondsToMicroseconds(Long.MAX_VALUE / 1_000L + 1L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTimelineDurationOverflowInsteadOfWrappingNegative() {
        TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(Long.MAX_VALUE),
                TransitionTimelinePlanner.ClipTiming(1L)
            ),
            emptyList()
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroOrNegativeClipDuration() {
        TransitionTimelinePlanner.plan(
            listOf(TransitionTimelinePlanner.ClipTiming(0)),
            emptyList()
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeMaximumOverlap() {
        TransitionTimelinePlanner.plan(
            listOf(TransitionTimelinePlanner.ClipTiming(1_000)),
            emptyList(),
            maxOverlapMs = -1
        )
    }

    @Test fun reportsBoundariesWhereNoPositiveOverlapCanFit() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(1L),
                TransitionTimelinePlanner.ClipTiming(1_000L),
                TransitionTimelinePlanner.ClipTiming(1_000L)
            ),
            emptyList()
        )

        assertEquals(listOf(0), plan.untransitionableBoundaryIndices)
        assertEquals(listOf(1), plan.transitions.map { it.boundaryIndex })
        assertEquals(1, plan.overlaySegments.size)
        assertEquals(1_751L, plan.totalDurationMs)
    }

    @Test fun zeroMaximumOverlapReportsEveryBoundaryAsUntransitionable() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(1_000L),
                TransitionTimelinePlanner.ClipTiming(1_000L)
            ),
            emptyList(),
            maxOverlapMs = 0L
        )

        assertEquals(listOf(0), plan.untransitionableBoundaryIndices)
        assertTrue(plan.transitions.isEmpty())
        assertTrue(plan.overlaySegments.isEmpty())
        assertEquals(2_000L, plan.totalDurationMs)
    }


    @Test fun createsTransitionAtEveryAdjacentBoundaryIncludingManualSplits() {
        val plan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(1_000L),
                TransitionTimelinePlanner.ClipTiming(1_000L),
                TransitionTimelinePlanner.ClipTiming(1_000L)
            ),
            emptyList()
        )

        assertEquals(listOf(0, 1), plan.transitions.map { it.boundaryIndex })
        assertEquals(2, plan.overlaySegments.size)
        assertTrue(plan.transitions.all { it.name == "Fade" })
        assertTrue(plan.transitions.all { it.durationMs == 250L })
        assertTrue(plan.untransitionableBoundaryIndices.isEmpty())
        assertEquals(2_500L, plan.totalDurationMs)
    }


    @Test fun variedClipLengthsPreserveAllTimelineInvariantsAcrossLargeProjects() {
        val durations = List(257) { index -> (151L + (index * 73L) % 4_000L) }
        val clips = durations.map { TransitionTimelinePlanner.ClipTiming(it) }
        val requests = List(durations.size - 1) { index ->
            TransitionTimelinePlanner.TransitionRequest(
                if (index % 4 == 0) "Slide" else if (index % 4 == 1) "Zoom" else if (index % 4 == 2) "Flash" else "Fade",
                50L + (index * 97L) % 1_200L
            )
        }

        val plan = TransitionTimelinePlanner.plan(clips, requests)
        val expectedOverlap = plan.transitions.sumOf { it.durationMs }

        assertEquals(durations.size, plan.mainSegments.size)
        assertEquals(durations.size - 1, plan.transitions.size)
        assertEquals(durations.size - 1, plan.overlaySegments.size)
        assertEquals(durations.sum() - expectedOverlap, plan.totalDurationMs)
        assertEquals(plan.totalDurationMs, plan.mainSegments.last().timelineEndMs)
        assertTrue(plan.transitions.zipWithNext().all { (left, right) ->
            left.endMs <= right.startMs
        })
        plan.transitions.forEachIndexed { index, window ->
            assertEquals(index, window.boundaryIndex)
            assertEquals(plan.clipTimelineStartsMs[index + 1], window.startMs)
            assertEquals(window.startMs, plan.overlaySegments[index].timelineStartMs)
            assertEquals(window.durationMs, plan.overlaySegments[index].durationMs)
            assertTrue(window.durationMs <= durations[index] / 2L)
            assertTrue(window.durationMs <= durations[index + 1] / 2L)
        }
    }
}
