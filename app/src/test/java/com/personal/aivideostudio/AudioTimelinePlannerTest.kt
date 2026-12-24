package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTimelinePlannerTest {
    @Test
    fun emptyRequestsProduceEmptyAudioPlan() {
        val plan = AudioTimelinePlanner.plan(emptyList(), totalDurationMs = 4_000L)
        assertTrue(plan.lanes.isEmpty())
        assertEquals(4_000L, plan.totalDurationMs)
        assertEquals(0, plan.skippedSegmentCount)
    }

    @Test
    fun alignsTrimmedClipAudioToVideoTimelineStart() {
        val plan = AudioTimelinePlanner.plan(
            listOf(
                AudioTimelinePlanner.SegmentRequest(
                    sourceStartMs = 2_000L,
                    sourceEndMs = 7_000L,
                    timelineStartMs = 3_500L,
                    outputDurationMs = 5_000L
                )
            ),
            totalDurationMs = 9_000L
        )
        val lane = plan.lanes.single()
        assertEquals(2_000L, lane.sourceStartMs)
        assertEquals(7_000L, lane.sourceEndMs)
        assertEquals(3_500L, lane.timelineStartMs)
        assertEquals(3_500L, lane.leadingSilenceMs)
        assertEquals(8_500L, lane.timelineEndMs)
    }

    @Test
    fun preservesOverlappingAudioLanesAcrossTransitionBoundary() {
        val plan = AudioTimelinePlanner.plan(
            listOf(
                AudioTimelinePlanner.SegmentRequest(0L, 5_000L, 0L, 5_000L),
                AudioTimelinePlanner.SegmentRequest(0L, 4_000L, 4_000L, 4_000L)
            ),
            totalDurationMs = 8_000L
        )
        assertEquals(2, plan.lanes.size)
        assertEquals(5_000L, plan.lanes[0].timelineEndMs)
        assertEquals(4_000L, plan.lanes[1].timelineStartMs)
        assertEquals(1_000L, plan.lanes[0].timelineEndMs - plan.lanes[1].timelineStartMs)
    }

    @Test
    fun keepsSplitSegmentsAsSeparateOrderedLanes() {
        val plan = AudioTimelinePlanner.plan(
            listOf(
                AudioTimelinePlanner.SegmentRequest(0L, 2_000L, 0L, 2_000L),
                AudioTimelinePlanner.SegmentRequest(2_000L, 5_000L, 2_000L, 3_000L)
            ),
            totalDurationMs = 5_000L
        )
        assertEquals(listOf(0L, 2_000L), plan.lanes.map { it.sourceStartMs })
        assertEquals(listOf(0L, 2_000L), plan.lanes.map { it.timelineStartMs })
        assertEquals(listOf(2_000L, 3_000L), plan.lanes.map { it.outputDurationMs })
    }

    @Test
    fun carriesPlaybackSpeedWithoutChangingPlannedOutputDuration() {
        val plan = AudioTimelinePlanner.plan(
            listOf(
                AudioTimelinePlanner.SegmentRequest(
                    sourceStartMs = 1_000L,
                    sourceEndMs = 5_000L,
                    timelineStartMs = 500L,
                    outputDurationMs = 2_000L,
                    playbackSpeed = 2f
                )
            ),
            totalDurationMs = 2_500L
        )
        assertEquals(2f, plan.lanes.single().playbackSpeed)
        assertEquals(2_000L, plan.lanes.single().outputDurationMs)
    }

    @Test
    fun keepsMusicAndVoiceoverAsIndependentAudioLanesWithTheirOwnOffsets() {
        val plan = AudioTimelinePlanner.plan(
            listOf(
                AudioTimelinePlanner.SegmentRequest(
                    sourceStartMs = 0L,
                    sourceEndMs = 8_000L,
                    timelineStartMs = 1_250L,
                    outputDurationMs = 4_000L
                ),
                AudioTimelinePlanner.SegmentRequest(
                    sourceStartMs = 0L,
                    sourceEndMs = 3_000L,
                    timelineStartMs = 2_750L,
                    outputDurationMs = 2_500L
                )
            ),
            totalDurationMs = 7_000L
        )

        // Music and Voiceover are independent sequences, not coalesced into
        // the embedded-audio lane belonging to a manually split video.
        assertEquals(2, plan.lanes.size)
        assertEquals(listOf(1_250L, 2_750L), plan.lanes.map { it.timelineStartMs })
        assertEquals(listOf(4_000L, 2_500L), plan.lanes.map { it.outputDurationMs })
        assertEquals(5_250L, plan.lanes[0].timelineEndMs)
        assertEquals(5_250L, plan.lanes[1].timelineEndMs)
    }

    @Test
    fun omitsMutedAndSilentSourcesButCountsThem() {
        val plan = AudioTimelinePlanner.plan(
            listOf(
                AudioTimelinePlanner.SegmentRequest(0L, 1_000L, 0L, 1_000L, hasAudio = false),
                AudioTimelinePlanner.SegmentRequest(0L, 1_000L, 1_000L, 1_000L, muted = true),
                AudioTimelinePlanner.SegmentRequest(0L, 1_000L, 2_000L, 1_000L)
            ),
            totalDurationMs = 3_000L
        )
        assertEquals(1, plan.lanes.size)
        assertEquals(2, plan.skippedSegmentCount)
        assertEquals(2_000L, plan.lanes.single().timelineStartMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAudioPastVideoEnd() {
        AudioTimelinePlanner.plan(
            listOf(AudioTimelinePlanner.SegmentRequest(0L, 2_000L, 1_000L, 2_000L)),
            totalDurationMs = 2_500L
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidPlaybackSpeed() {
        AudioTimelinePlanner.plan(
            listOf(AudioTimelinePlanner.SegmentRequest(0L, 1_000L, 0L, 1_000L, Float.NaN)),
            totalDurationMs = 1_000L
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTimelineOverflow() {
        AudioTimelinePlanner.plan(
            listOf(
                AudioTimelinePlanner.SegmentRequest(
                    0L, 1L, Long.MAX_VALUE, 1L
                )
            ),
            totalDurationMs = Long.MAX_VALUE
        )
    }

    @Test
    fun mapsSourceAudioToTransitionAdjustedClipStarts() {
        val videoPlan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(5_000L),
                TransitionTimelinePlanner.ClipTiming(4_000L)
            ),
            listOf(TransitionTimelinePlanner.TransitionRequest("Fade", 1_000L))
        )
        val audioPlan = AudioTimelinePlanner.planForTransitionTimeline(
            listOf(
                AudioTimelinePlanner.ClipAudioRequest(0, 0L, 5_000L, 5_000L),
                AudioTimelinePlanner.ClipAudioRequest(1, 0L, 4_000L, 4_000L)
            ),
            videoPlan
        )

        assertEquals(8_000L, audioPlan.totalDurationMs)
        assertEquals(listOf(0L, 4_000L), audioPlan.lanes.map { it.timelineStartMs })
        assertEquals(5_000L, audioPlan.lanes[0].timelineEndMs)
        assertEquals(8_000L, audioPlan.lanes[1].timelineEndMs)
        assertEquals(1_000L, audioPlan.lanes[0].timelineEndMs - audioPlan.lanes[1].timelineStartMs)
    }

    @Test
    fun mapsSplitSegmentAudioUsingEachPlannedSegmentStart() {
        val videoPlan = TransitionTimelinePlanner.plan(
            listOf(
                TransitionTimelinePlanner.ClipTiming(2_000L),
                TransitionTimelinePlanner.ClipTiming(3_000L)
            ),
            listOf(TransitionTimelinePlanner.TransitionRequest("Fade", 500L))
        )
        val audioPlan = AudioTimelinePlanner.planForTransitionTimeline(
            listOf(
                AudioTimelinePlanner.ClipAudioRequest(0, 1_000L, 3_000L, 2_000L),
                AudioTimelinePlanner.ClipAudioRequest(1, 3_000L, 6_000L, 3_000L)
            ),
            videoPlan
        )

        assertEquals(listOf(0L, 1_500L), audioPlan.lanes.map { it.timelineStartMs })
        assertEquals(listOf(1_000L, 3_000L), audioPlan.lanes.map { it.sourceStartMs })
        assertEquals(4_500L, audioPlan.totalDurationMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAudioRequestForMissingTransitionSegment() {
        val videoPlan = TransitionTimelinePlanner.plan(
            listOf(TransitionTimelinePlanner.ClipTiming(1_000L)),
            emptyList()
        )
        AudioTimelinePlanner.planForTransitionTimeline(
            listOf(AudioTimelinePlanner.ClipAudioRequest(1, 0L, 1_000L, 1_000L)),
            videoPlan
        )
    }

    @Test
    fun coalescesSplitEmbeddedAudioWithoutApplyingTransitionOverlapToSourceTimeline() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    sourceGroupId = 7, sourceStartMs = 0L, sourceEndMs = 2_000L,
                    timelineStartMs = 0L, outputDurationMs = 2_000L
                ),
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    sourceGroupId = 7, sourceStartMs = 2_000L, sourceEndMs = 5_000L,
                    timelineStartMs = 1_500L, outputDurationMs = 3_000L
                )
            )
        )

        val lane = lanes.single()
        assertEquals(7, lane.sourceGroupId)
        assertEquals(0, lane.firstSegmentIndex)
        assertEquals(1, lane.lastSegmentIndex)
        assertEquals(0L, lane.sourceStartMs)
        assertEquals(5_000L, lane.sourceEndMs)
        assertEquals(0L, lane.timelineStartMs)
        assertEquals(5_000L, lane.outputDurationMs)
        assertEquals(5_000L, lane.timelineEndMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeTimelineStartOnCoalescedSplitSegment() {
        AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    1, 0L, 1_000L, 0L, 1_000L
                ),
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    1, 1_000L, 2_000L, -1L, 1_000L
                )
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlappingOrDuplicateSourceRangesInsteadOfExportingRepeatedAudio() {
        AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(3, 0L, 1_000L, 0L, 1_000L),
                AudioTimelinePlanner.SplitSourceSegmentRequest(3, 500L, 1_500L, 1_000L, 1_000L)
            )
        )
    }

    @Test
    fun allowsSourceGapsWithoutFalselyCoalescingThem() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(3, 0L, 1_000L, 0L, 1_000L),
                AudioTimelinePlanner.SplitSourceSegmentRequest(3, 1_250L, 2_000L, 1_000L, 750L)
            )
        )
        assertEquals(2, lanes.size)
        assertEquals(listOf(0L, 1_000L), lanes.map { it.timelineStartMs })
        assertEquals(listOf(1_000L, 2_000L), lanes.map { it.sourceEndMs })
    }

    @Test
    fun continuousSplitAudioUsesSourceRangesOnceDespiteVideoTransitionOverlap() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(9, 0L, 1_200L, 0L, 1_200L),
                AudioTimelinePlanner.SplitSourceSegmentRequest(9, 1_200L, 2_700L, 950L, 1_500L),
                AudioTimelinePlanner.SplitSourceSegmentRequest(9, 2_700L, 4_000L, 2_150L, 1_300L)
            )
        )

        assertEquals(1, lanes.size)
        assertEquals(0L, lanes.single().sourceStartMs)
        assertEquals(4_000L, lanes.single().sourceEndMs)
        assertEquals(0L, lanes.single().timelineStartMs)
        assertEquals(4_000L, lanes.single().outputDurationMs)
        assertEquals(4_000L, lanes.single().timelineEndMs)
    }

    @Test
    fun doesNotMergeDifferentImportedSourcesOrDiscontinuousRanges() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(1, 0L, 1_000L, 0L, 1_000L),
                AudioTimelinePlanner.SplitSourceSegmentRequest(1, 1_100L, 2_000L, 1_000L, 900L),
                AudioTimelinePlanner.SplitSourceSegmentRequest(2, 0L, 1_000L, 1_900L, 1_000L)
            )
        )
        assertEquals(3, lanes.size)
        assertEquals(listOf(1, 1, 2), lanes.map { it.sourceGroupId })
    }

    @Test
    fun doesNotMergeSegmentsWithDifferentSpeedCurves() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    1, 0L, 1_000L, 0L, 1_000L, playbackSpeed = 1f, speedCurve = "None"
                ),
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    1, 1_000L, 2_000L, 750L, 1_000L, playbackSpeed = 1f, speedCurve = "Hero"
                )
            )
        )
        assertEquals(2, lanes.size)
        assertEquals(0L, lanes[0].timelineStartMs)
        assertEquals(1_000L, lanes[1].timelineStartMs)
    }

    @Test
    fun extendsVisualTailOnlyWhenContinuousSplitAudioOutlastsVideo() {
        val lane = AudioTimelinePlanner.ContinuousSourceAudioLane(
            sourceGroupId = 1, firstSegmentIndex = 0, lastSegmentIndex = 1,
            sourceStartMs = 0L, sourceEndMs = 5_000L, timelineStartMs = 0L,
            outputDurationMs = 5_000L, playbackSpeed = 1f, speedCurve = "None"
        )
        assertEquals(500L, AudioTimelinePlanner.requiredVideoTailDurationMs(4_500L, listOf(lane)))
        assertEquals(0L, AudioTimelinePlanner.requiredVideoTailDurationMs(5_000L, listOf(lane)))
        assertEquals(0L, AudioTimelinePlanner.requiredVideoTailDurationMs(5_500L, listOf(lane)))
        assertEquals(0L, AudioTimelinePlanner.requiredVideoTailDurationMs(4_500L, emptyList()))
    }

    @Test
    fun usesLatestEndAcrossMultipleContinuousAudioLanes() {
        val lanes = listOf(
            AudioTimelinePlanner.ContinuousSourceAudioLane(
                1, 0, 1, 0L, 5_000L, 0L, 5_000L, 1f, "None"
            ),
            AudioTimelinePlanner.ContinuousSourceAudioLane(
                2, 2, 3, 0L, 4_000L, 3_000L, 4_000L, 1f, "None"
            )
        )
        assertEquals(2_500L, AudioTimelinePlanner.requiredVideoTailDurationMs(4_500L, lanes))
    }

    @Test
    fun keepsAdjacentEmbeddedAudioContinuousAcrossPlaybackSpeedChanges() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    4, 0L, 2_000L, 0L, 2_000L, playbackSpeed = 1f
                ),
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    4, 2_000L, 4_000L, 1_500L, 1_000L, playbackSpeed = 2f
                )
            )
        )

        assertEquals(2, lanes.size)
        assertEquals(listOf(0L, 2_000L), lanes.map { it.timelineStartMs })
        assertEquals(listOf(2_000L, 1_000L), lanes.map { it.outputDurationMs })
        assertEquals(3_000L, lanes.last().timelineEndMs)
    }

    @Test
    fun computesVisualTailFromFinalSpeedAdjustedAudioLane() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    4, 0L, 2_000L, 0L, 2_000L, playbackSpeed = 1f
                ),
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    4, 2_000L, 4_000L, 1_500L, 1_000L, playbackSpeed = 2f
                )
            )
        )

        assertEquals(500L, AudioTimelinePlanner.requiredVideoTailDurationMs(2_500L, lanes))
    }

    @Test
    fun noSplitEmbeddedAudioMeansNoVisualTail() {
        assertEquals(0L, AudioTimelinePlanner.requiredVideoTailDurationMs(7_000L, emptyList()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverflowWhenFindingContinuousAudioEnd() {
        val lane = AudioTimelinePlanner.ContinuousSourceAudioLane(
            1, 0, 0, 0L, 1L, Long.MAX_VALUE, 1L, 1f, "None"
        )
        AudioTimelinePlanner.requiredVideoTailDurationMs(1_000L, listOf(lane))
    }

    @Test
    fun skipsMutedAndSilentSplitAudioWithoutCreatingLanes() {
        val lanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    1, 0L, 1_000L, 0L, 1_000L, hasAudio = false
                ),
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    2, 0L, 1_000L, 0L, 1_000L, muted = true
                )
            )
        )
        assertTrue(lanes.isEmpty())
    }

    @Test
    fun contiguousSplitAudioUsesOneSourceAnchoredSpeedCurveDuration() {
        val firstDuration = TransitionSpeedTimeline.outputDurationMs(0L, 1_000L, 1f, "Montage")
        val secondDuration = TransitionSpeedTimeline.outputDurationMs(1_000L, 2_000L, 1f, "Montage")
        val lane = AudioTimelinePlanner.groupContiguousSourceSegments(
            listOf(
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    sourceGroupId = 7,
                    sourceStartMs = 0L,
                    sourceEndMs = 1_000L,
                    timelineStartMs = 0L,
                    outputDurationMs = firstDuration,
                    playbackSpeed = 1f,
                    speedCurve = "Montage"
                ),
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    sourceGroupId = 7,
                    sourceStartMs = 1_000L,
                    sourceEndMs = 2_000L,
                    timelineStartMs = firstDuration,
                    outputDurationMs = secondDuration,
                    playbackSpeed = 1f,
                    speedCurve = "Montage"
                )
            )
        ).single()
        assertEquals(TransitionSpeedTimeline.outputDurationMs(0L, 2_000L, 1f, "Montage"), lane.outputDurationMs)
        assertEquals(0L, lane.sourceStartMs)
        assertEquals(2_000L, lane.sourceEndMs)
    }

}

class AudioVideoSyncPolicyTest {
    @Test fun acceptsAudioDurationWithinEncoderTolerance() {
        assertTrue(AudioVideoSyncPolicy.isWithinDurationTolerance(10_000L, 11_400L))
        assertTrue(AudioVideoSyncPolicy.isWithinDurationTolerance(10_000L, 8_500L))
    }

    @Test fun rejectsAudioThatEndsTooEarlyOrTooLate() {
        assertTrue(!AudioVideoSyncPolicy.isWithinDurationTolerance(10_000L, 8_499L))
        assertTrue(!AudioVideoSyncPolicy.isWithinDurationTolerance(10_000L, 11_501L))
    }

    @Test fun reportsAbsoluteDurationDrift() {
        assertEquals(250L, AudioVideoSyncPolicy.durationDriftMs(10_000L, 9_750L))
        assertEquals(250L, AudioVideoSyncPolicy.durationDriftMs(10_000L, 10_250L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeExpectedAudioEnd() {
        AudioVideoSyncPolicy.durationDriftMs(-1L, 0L)
    }
}
