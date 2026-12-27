package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionFrameSamplePolicyTest {
    @Test fun samplesStartMiddleNearEndAndTransitionBoundariesInOrder() {
        assertEquals(
            listOf(0L, 100L, 500L, 900L, 999L),
            TransitionFrameSamplePolicy.sampleTimesMs(
                1_000L,
                listOf(100L, 500L, 999L, 1_500L)
            )
        )
    }

    @Test fun clampsDuplicateAndOutOfRangeBoundarySamples() {
        assertEquals(
            listOf(0L, 25L, 49L),
            TransitionFrameSamplePolicy.sampleTimesMs(50L, listOf(-100L, 0L, 49L, 500L))
        )
    }

    @Test fun emptyBoundaryListStillChecksStartMiddleAndNearEnd() {
        assertEquals(
            listOf(0L, 500L, 900L),
            TransitionFrameSamplePolicy.sampleTimesMs(1_000L, emptyList())
        )
    }

    @Test fun capsLargeTransitionListsToTwentyFourDistributedBoundarySamples() {
        val boundaries = (1L..1_000L).map { it * 10L }
        val samples = TransitionFrameSamplePolicy.sampleTimesMs(20_000L, boundaries)
        assertEquals(27, samples.size)
        assertEquals(10L, samples[1])
        assertEquals(10_000L, samples[samples.size / 2])
        assertEquals(10_000L, samples[12])
        assertEquals(10_000L, samples[13])
        assertEquals(10_000L, samples[14])
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownOrEmptyRenderedDuration() {
        TransitionFrameSamplePolicy.sampleTimesMs(0L, emptyList())
    }
}
