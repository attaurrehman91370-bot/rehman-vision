package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class TransitionSpeedTimelineTest {
    @Test fun splitSourceTimeMapsToTrimmedAndSpeedAdjustedOutputOffset() {
        assertEquals(0L, TransitionSpeedTimeline.outputOffsetMs(2_500L, 2_500L, 1f, "Montage"))
        assertEquals(
            TransitionSpeedTimeline.outputDurationMs(2_500L, 3_750L, 1f, "Montage"),
            TransitionSpeedTimeline.outputOffsetMs(2_500L, 3_750L, 1f, "Montage")
        )
        assertEquals(625L, TransitionSpeedTimeline.outputOffsetMs(2_500L, 3_750L, 2f, "None"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSplitPointBeforeTrimmedSourceStart() {
        TransitionSpeedTimeline.outputOffsetMs(2_000L, 1_999L, 1f, "None")
    }

    @Test fun noneCurveRetainsConstantSpeedMath() {
        assertEquals(2_000L, TransitionSpeedTimeline.outputDurationMs(0L, 4_000L, 2f, "None"))
        assertEquals(1_000L, TransitionSpeedTimeline.sourceOffsetMsForOutputMs(0L, 4_000L, 2f, "None", 500L))
    }

    @Test fun montageDurationIntegratesEachOneSecondSourcePhase() {
        assertEquals(4_188L, TransitionSpeedTimeline.outputDurationMs(0L, 4_000L, 1f, "Montage"))
    }

    @Test fun optimizedCurveDurationMatchesPerPhaseReferenceAcrossRanges() {
        val curves = listOf("Montage", "Hero", "Jump Cut")
        curves.forEach { curve ->
            for (start in 0L..9_000L step 137L) {
                val end = start + 1L + ((start * 17L) % 13_000L)
                val expected = referenceOutputDuration(start, end, 1.37f, curve)
                val actual = TransitionSpeedTimeline.outputDurationMs(start, end, 1.37f, curve)
                assertTrue("$curve $start..$end: expected $expected, got $actual", kotlin.math.abs(expected - actual) <= 1L)
            }
        }
    }

    @Test fun longCurveDurationUsesConstantCycleWork() {
        val sourceDurationMs = 12L * 60L * 60L * 1_000L
        val oneCycle = (0L until 4L).sumOf { phase ->
            1_000.0 / (1f * TransitionSpeedTimeline.factorAt(phase * 1_000L, "Montage"))
        }
        val expected = (sourceDurationMs / 4_000L).toDouble().times(oneCycle).roundToLong()
        assertEquals(expected, TransitionSpeedTimeline.outputDurationMs(0L, sourceDurationMs, 1f, "Montage"))
    }

    private fun referenceOutputDuration(startMs: Long, endMs: Long, baseSpeed: Float, curve: String): Long {
        var cursor = startMs
        var outputMs = 0.0
        while (cursor < endMs) {
            val step = 1_000L - cursor % 1_000L
            val end = minOf(endMs, cursor + minOf(step, endMs - cursor))
            val speed = (baseSpeed.coerceIn(0.2f, 8f) * TransitionSpeedTimeline.factorAt(cursor, curve)).coerceIn(0.2f, 8f)
            outputMs += (end - cursor).toDouble() / speed.toDouble()
            cursor = end
        }
        return outputMs.roundToLong().coerceAtLeast(1L)
    }

    @Test fun subSecondMontageSpanUsesItsActualSpeedPhase() {
        // A 4 ms source span remains inside the first 1-second Montage phase.
        // At 1.8x it produces about 2.22 ms, rounded once to 2 ms.
        assertEquals(2L, TransitionSpeedTimeline.outputDurationMs(0L, 4L, 1f, "Montage"))
    }

    @Test fun splittingAtSpeedPhaseBoundariesDoesNotAccumulateRoundingDrift() {
        val whole = TransitionSpeedTimeline.outputDurationMs(0L, 120_000L, 1f, "Montage")
        val split = (0L until 120_000L step 1_000L).sumOf { start ->
            TransitionSpeedTimeline.outputDurationMs(start, start + 1_000L, 1f, "Montage")
        }
        assertTrue(kotlin.math.abs(whole - split) <= 1L)
    }

    @Test fun binarySourceOffsetMatchesPerPhaseReferenceAcrossRanges() {
        val curves = listOf("Montage", "Hero", "Jump Cut")
        curves.forEach { curve ->
            for (start in 0L..8_000L step 251L) {
                val end = start + 2_000L + ((start * 13L) % 9_000L)
                val duration = TransitionSpeedTimeline.outputDurationMs(start, end, 1.4f, curve)
                for (output in 1L until duration step 113L) {
                    val expected = referenceSourceOffset(start, end, 1.4f, curve, output)
                    val actual = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(start, end, 1.4f, curve, output)
                    assertTrue("$curve $start..$end at $output: expected $expected, got $actual",
                        kotlin.math.abs(expected - actual) <= 2L)
                }
            }
        }
    }

    @Test fun longSourceOffsetMappingSkipsCompleteCurveCycles() {
        val sourceEnd = 12L * 60L * 60L * 1_000L
        val sourcePositions = listOf(1_237L, 123_456L, 4L * 60L * 60L * 1_000L + 12_345L, sourceEnd - 1_337L)
        sourcePositions.forEach { sourcePosition ->
            val outputPosition = TransitionSpeedTimeline.outputDurationMs(0L, sourcePosition, 1.25f, "Montage")
            val recovered = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
                0L, sourceEnd, 1.25f, "Montage", outputPosition
            )
            assertTrue("source=$sourcePosition recovered=$recovered", kotlin.math.abs(recovered - sourcePosition) <= 2L)
        }
    }

    @Test fun sourceOffsetBinarySearchHandlesVeryShortRanges() {
        val result = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(10L, 20L, 0.2f, "Hero", 1L)
        assertTrue(result in 0L..10L)
    }

    private fun referenceSourceOffset(
        sourceStartMs: Long,
        sourceEndMs: Long,
        baseSpeed: Float,
        curve: String,
        outputOffsetMs: Long
    ): Long {
        if (outputOffsetMs == 0L) return 0L
        var cursor = sourceStartMs
        var remainingOutput = outputOffsetMs.toDouble()
        while (cursor < sourceEndMs) {
            val step = 1_000L - cursor % 1_000L
            val end = minOf(sourceEndMs, cursor + minOf(step, sourceEndMs - cursor))
            val speed = (baseSpeed.coerceIn(0.2f, 8f) * TransitionSpeedTimeline.factorAt(cursor, curve)).coerceIn(0.2f, 8f)
            val outputSpan = (end - cursor).toDouble() / speed.toDouble()
            if (remainingOutput <= outputSpan) {
                val sourceDelta = (remainingOutput * speed.toDouble()).roundToLong()
                return (cursor - sourceStartMs + sourceDelta).coerceIn(0L, sourceEndMs - sourceStartMs)
            }
            remainingOutput -= outputSpan
            cursor = end
        }
        return sourceEndMs - sourceStartMs
    }

    @Test fun sourceOffsetMappingRemainsMonotonicAcrossSpeedPhases() {
        val offsets = (0L..4_000L step 250L).map { output ->
            TransitionSpeedTimeline.sourceOffsetMsForOutputMs(0L, 8_000L, 1f, "Montage", output)
        }
        assertTrue(offsets.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(offsets.all { it in 0L..8_000L })
    }

    @Test fun sourceOffsetInvertsTheIntegratedMontageTimeline() {
        assertEquals(1_289L, TransitionSpeedTimeline.sourceOffsetMsForOutputMs(0L, 4_000L, 1f, "Montage", 1_000L))
    }

    @Test fun speedProviderUsesEditedItemZeroAsOriginalClippedSourceStart() {
        val provider = TransitionSpeedTimeline.speedProvider(1_500L, 1f, "Montage")
        assertEquals(0.65f, provider.getSpeed(0L), 0f)
        assertEquals(1.8f, provider.getSpeed(500_000L), 0f)
        assertEquals(500_000L, provider.getNextSpeedChangeTimeUs(0L))
    }

    @Test fun overlapClippedStartKeepsOriginalSpeedCurvePhase() {
        val clippedSourceStart = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(0L, 4_000L, 1f, "Montage", 700L)
        assertEquals(1_094L, clippedSourceStart)
        assertEquals(0.65f, TransitionSpeedTimeline.speedProvider(clippedSourceStart, 1f, "Montage").getSpeed(0L), 0f)
        assertEquals(1.8f, TransitionSpeedTimeline.speedProvider(0L, 1f, "Montage").getSpeed(0L), 0f)
    }

    @Test fun speedCurvePhaseIsAnchoredToOriginalSourceTimeAcrossSplits() {
        assertEquals(1.8f, TransitionSpeedTimeline.speedAt(0L, 0L, 1f, "Montage"), 0f)
        assertEquals(0.65f, TransitionSpeedTimeline.speedAt(0L, 1_000_000L, 1f, "Montage"), 0f)
        assertEquals(0.65f, TransitionSpeedTimeline.speedAt(1_000L, 0L, 1f, "Montage"), 0f)
        assertEquals(1.8f, TransitionSpeedTimeline.speedAt(2_000L, 0L, 1f, "Montage"), 0f)
    }

    @Test fun nextChangeTimeUsesOriginalSourceClock() {
        assertEquals(500_000L, TransitionSpeedTimeline.nextSpeedChangeTimeUs(500L, 0L))
        assertEquals(1_500_000L, TransitionSpeedTimeline.nextSpeedChangeTimeUs(500L, 1_000_000L))
    }

    @Test fun durationAndInverseMappingStayBoundedForHeroAndJumpCut() {
        listOf("Hero", "Jump Cut").forEach { curve ->
            val duration = TransitionSpeedTimeline.outputDurationMs(250L, 5_250L, 1.25f, curve)
            assertTrue(duration > 0L)
            val source = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(250L, 5_250L, 1.25f, curve, duration / 2L)
            assertTrue(source in 0L..5_000L)
        }
    }

    @Test fun trimmedClipSpeedChangeKeepsTheSameSourceFrameAtItsNewOutputPosition() {
        val trimStart = 2_500L
        val sourceFrame = 3_250L
        val oldOutput = TransitionSpeedTimeline.outputDurationMs(trimStart, sourceFrame, 1f, "Montage")
        val recoveredSource = trimStart + TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
            trimStart, 5_000L, 1f, "Montage", oldOutput
        )
        assertTrue(kotlin.math.abs(recoveredSource - sourceFrame) <= 2L)

        val newOutput = TransitionSpeedTimeline.outputDurationMs(trimStart, sourceFrame, 2f, "Montage")
        assertTrue(newOutput in 1L until oldOutput)
    }

    @Test fun trimmedOutputSeekNeverEscapesTheSelectedSourceRange() {
        val trimStart = 1_250L
        val trimEnd = 3_750L
        val duration = TransitionSpeedTimeline.outputDurationMs(trimStart, trimEnd, 1.5f, "Hero")
        val beforeStart = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
            trimStart, trimEnd, 1.5f, "Hero", 0L
        )
        val afterEnd = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
            trimStart, trimEnd, 1.5f, "Hero", duration + 10_000L
        )
        assertEquals(0L, beforeStart)
        assertEquals(trimEnd - trimStart, afterEnd)
    }
}
