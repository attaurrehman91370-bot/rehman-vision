package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMotionSceneDetectorTest {
    @Test
    fun identicalFramesDoNotCreateSceneBoundary() {
        val frame = IntArray(24 * 14) { 0xff406080.toInt() }
        assertEquals(0f, AutoMotionSceneDetector.changeScore(frame, frame.copyOf()), 0f)
        assertFalse(AutoMotionSceneDetector.isSceneChange(frame, frame.copyOf()))
    }

    @Test
    fun hardCutBetweenVeryDifferentFramesIsDetected() {
        val first = IntArray(24 * 14) { 0xff101010.toInt() }
        val second = IntArray(24 * 14) { 0xffeeeeee.toInt() }
        assertTrue(AutoMotionSceneDetector.changeScore(first, second) > 0.8f)
        assertTrue(AutoMotionSceneDetector.isSceneChange(first, second))
    }

    @Test
    fun smallColorChangeDoesNotTriggerDefaultCutThreshold() {
        val first = IntArray(24 * 14) { 0xff505050.toInt() }
        val second = IntArray(24 * 14) { 0xff606060.toInt() }
        assertFalse(AutoMotionSceneDetector.isSceneChange(first, second))
    }

    @Test
    fun customThresholdIsClampedAndApplied() {
        val first = IntArray(4) { 0xff000000.toInt() }
        val second = IntArray(4) { 0xff404040.toInt() }
        assertFalse(AutoMotionSceneDetector.isSceneChange(first, second, 0.5f))
        assertTrue(AutoMotionSceneDetector.isSceneChange(first, second, 0.1f))
        assertFalse(AutoMotionSceneDetector.isSceneChange(first, second, Float.NaN))
    }

    @Test
    fun emptyOrMismatchedSignaturesAreSafe() {
        assertEquals(0f, AutoMotionSceneDetector.changeScore(intArrayOf(), intArrayOf()), 0f)
        assertEquals(0f, AutoMotionSceneDetector.changeScore(intArrayOf(1), intArrayOf(1, 2)), 0f)
        assertFalse(AutoMotionSceneDetector.isSceneChange(intArrayOf(1), intArrayOf(1, 2)))
    }
    @Test
    fun sceneBoundariesAreChronologicalAndRespectMinimumSpacing() {
        val dark = IntArray(24 * 14) { 0xff101010.toInt() }
        val light = IntArray(24 * 14) { 0xffeeeeee.toInt() }
        val samples = listOf(
            AutoMotionSceneDetector.FrameSample(0L, dark),
            AutoMotionSceneDetector.FrameSample(1_000L, light),
            AutoMotionSceneDetector.FrameSample(1_500L, light),
            AutoMotionSceneDetector.FrameSample(2_200L, dark),
            AutoMotionSceneDetector.FrameSample(3_000L, dark),
            AutoMotionSceneDetector.FrameSample(3_500L, light),
            AutoMotionSceneDetector.FrameSample(4_500L, light)
        )
        assertEquals(
            listOf(1_000L, 2_200L, 3_500L),
            AutoMotionSceneDetector.detectBoundaries(samples, minimumSpacingMs = 1_000L)
        )
    }

    @Test
    fun sceneBoundaryCountIsBoundedAndInvalidLimitsReturnEmpty() {
        val dark = IntArray(4) { 0xff000000.toInt() }
        val light = IntArray(4) { 0xffffffff.toInt() }
        val samples = listOf(
            AutoMotionSceneDetector.FrameSample(0L, dark),
            AutoMotionSceneDetector.FrameSample(2_000L, light),
            AutoMotionSceneDetector.FrameSample(4_000L, light),
            AutoMotionSceneDetector.FrameSample(6_000L, dark),
            AutoMotionSceneDetector.FrameSample(8_000L, dark),
            AutoMotionSceneDetector.FrameSample(10_000L, light),
            AutoMotionSceneDetector.FrameSample(12_000L, light),
            AutoMotionSceneDetector.FrameSample(14_000L, dark),
            AutoMotionSceneDetector.FrameSample(16_000L, dark)
        )
        assertEquals(2, AutoMotionSceneDetector.detectBoundaries(samples, maximumBoundaries = 2).size)
        assertTrue(AutoMotionSceneDetector.detectBoundaries(samples, maximumBoundaries = 0).isEmpty())
    }

    @Test
    fun boundedSamplingIncludesClipEdgesAndStaysChronological() {
        assertEquals(
            listOf(500L, 1_500L, 2_500L, 3_499L),
            AutoMotionSceneDetector.sampleTimestamps(500L, 3_500L)
        )
        assertEquals(listOf(10L), AutoMotionSceneDetector.sampleTimestamps(10L, 11L))
        assertTrue(AutoMotionSceneDetector.sampleTimestamps(10L, 10L).isEmpty())
    }

    @Test
    fun longVideoSamplingNeverExceedsMaximumSampleCount() {
        val samples = AutoMotionSceneDetector.sampleTimestamps(
            0L, 60L * 60L * 1_000L, preferredIntervalMs = 1_000L, maximumSamples = 120
        )
        assertEquals(120, samples.size)
        assertTrue(samples.first() == 0L)
        assertTrue(samples.last() < 60L * 60L * 1_000L)
        assertTrue(samples.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun oneFrameFlashDoesNotCreateSceneBoundaries() {
        val dark = IntArray(24 * 14) { 0xff101010.toInt() }
        val flash = IntArray(24 * 14) { 0xffffffff.toInt() }
        val samples = listOf(
            AutoMotionSceneDetector.FrameSample(0L, dark),
            AutoMotionSceneDetector.FrameSample(1_000L, flash),
            AutoMotionSceneDetector.FrameSample(2_000L, dark),
            AutoMotionSceneDetector.FrameSample(3_000L, dark)
        )
        assertTrue(AutoMotionSceneDetector.detectBoundaries(samples).isEmpty())
    }

    @Test
    fun persistentSceneChangeIsRetainedAfterConfirmation() {
        val dark = IntArray(24 * 14) { 0xff101010.toInt() }
        val light = IntArray(24 * 14) { 0xffeeeeee.toInt() }
        val samples = listOf(
            AutoMotionSceneDetector.FrameSample(0L, dark),
            AutoMotionSceneDetector.FrameSample(1_000L, light),
            AutoMotionSceneDetector.FrameSample(2_000L, light),
            AutoMotionSceneDetector.FrameSample(3_000L, light)
        )
        assertEquals(listOf(1_000L), AutoMotionSceneDetector.detectBoundaries(samples))
    }

    @Test
    fun samplingHandlesMaximumDurationWithoutOverflowOrExceedingBudget() {
        val samples = AutoMotionSceneDetector.sampleTimestamps(
            0L, Long.MAX_VALUE, preferredIntervalMs = 1_000L, maximumSamples = 120
        )
        assertEquals(120, samples.size)
        assertEquals(0L, samples.first())
        assertTrue(samples.last() < Long.MAX_VALUE)
        assertTrue(samples.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun samplingRejectsNegativeSourceTimestamps() {
        assertTrue(AutoMotionSceneDetector.sampleTimestamps(-1L, 1_000L).isEmpty())
    }

    @Test
    fun boundarySpacingRemainsSafeAcrossLargeTimestampRanges() {
        val dark = IntArray(4) { 0xff000000.toInt() }
        val light = IntArray(4) { 0xffffffff.toInt() }
        val samples = listOf(
            AutoMotionSceneDetector.FrameSample(0L, dark),
            AutoMotionSceneDetector.FrameSample(Long.MAX_VALUE / 4L, light),
            AutoMotionSceneDetector.FrameSample(Long.MAX_VALUE / 3L, light),
            AutoMotionSceneDetector.FrameSample(Long.MAX_VALUE / 2L, dark),
            AutoMotionSceneDetector.FrameSample(Long.MAX_VALUE - 1L, dark)
        )
        assertEquals(
            listOf(Long.MAX_VALUE / 4L, Long.MAX_VALUE / 2L),
            AutoMotionSceneDetector.detectBoundaries(samples, minimumSpacingMs = 1_000L)
        )
    }
}
