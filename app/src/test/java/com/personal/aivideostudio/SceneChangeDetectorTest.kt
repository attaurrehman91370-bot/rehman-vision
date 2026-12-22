package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class SceneChangeDetectorTest {
    @Test fun detectsLocalSceneChangePeaks() {
        val samples = listOf(
            SceneChangeDetector.Sample(400, 0.05f),
            SceneChangeDetector.Sample(800, 0.12f),
            SceneChangeDetector.Sample(1200, 0.72f),
            SceneChangeDetector.Sample(1600, 0.10f),
            SceneChangeDetector.Sample(2000, 0.08f)
        )
        assertEquals(listOf(1200L), SceneChangeDetector.detect(samples))
    }

    @Test fun keepsStrongestPeakInsideMinimumSceneDuration() {
        val samples = listOf(
            SceneChangeDetector.Sample(400, 0.02f),
            SceneChangeDetector.Sample(800, 0.55f),
            SceneChangeDetector.Sample(1200, 0.12f),
            SceneChangeDetector.Sample(1600, 0.82f),
            SceneChangeDetector.Sample(2000, 0.04f),
            SceneChangeDetector.Sample(2800, 0.03f)
        )
        assertEquals(listOf(1600L), SceneChangeDetector.detect(samples, 1000L))
    }

    @Test fun ignoresLowDifferenceAndNonFiniteSamples() {
        val samples = listOf(
            SceneChangeDetector.Sample(400, 0.02f),
            SceneChangeDetector.Sample(800, 0.20f),
            SceneChangeDetector.Sample(1200, Float.NaN),
            SceneChangeDetector.Sample(1600, 0.03f)
        )
        assertEquals(emptyList<Long>(), SceneChangeDetector.detect(samples))
    }
}
