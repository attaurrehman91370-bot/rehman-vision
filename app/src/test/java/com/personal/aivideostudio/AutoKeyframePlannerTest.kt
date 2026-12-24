package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoKeyframePlannerTest {
    @Test fun detectsPositionMovementAndCreatesBoundedFrames() {
        val samples = (0..30).map { i ->
            AutoKeyframePlanner.Sample(i * 100L, centerX = 0.2f + i / 30f * 0.6f, centerY = 0.5f, subjectWidth = 0.2f, subjectHeight = 0.4f)
        }
        val plan = AutoKeyframePlanner.create(3000, samples)
        assertTrue(AutoKeyframePlanner.Property.POSITION in plan.properties)
        assertTrue(plan.frames.size <= 24)
        assertEquals(0L, plan.frames.first().timeMs)
        assertEquals(3000L, plan.frames.last().timeMs)
    }

    @Test fun stillImageGetsGentleScaleAnimation() {
        val plan = AutoKeyframePlanner.create(5000, listOf(
            AutoKeyframePlanner.Sample(0, subjectWidth = 0.2f, subjectHeight = 0.4f)
        ))
        assertTrue(AutoKeyframePlanner.Property.SCALE in plan.properties)
        assertEquals(2, plan.frames.size)
        assertTrue(plan.frames.last().zoom > plan.frames.first().zoom)
    }

    @Test fun detectsScaleChangeFromSubjectSize() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, subjectWidth = 0.1f, subjectHeight = 0.2f),
            AutoKeyframePlanner.Sample(1000, subjectWidth = 0.2f, subjectHeight = 0.4f)
        ))
        assertTrue(AutoKeyframePlanner.Property.SCALE in plan.properties)
    }

    @Test fun detectsFadeInFromConsistentLuminanceRise() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, luminance = 0.02f),
            AutoKeyframePlanner.Sample(400, luminance = 0.16f),
            AutoKeyframePlanner.Sample(700, luminance = 0.31f),
            AutoKeyframePlanner.Sample(1000, luminance = 0.48f)
        ))
        assertTrue(AutoKeyframePlanner.Property.OPACITY in plan.properties)
        assertEquals(0, plan.frames.first().opacity)
        assertEquals(100, plan.frames.last().opacity)
    }

    @Test fun doesNotInventRotationForStraightLineMovement() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, centerX = 0.1f, centerY = 0.2f),
            AutoKeyframePlanner.Sample(500, centerX = 0.5f, centerY = 0.4f),
            AutoKeyframePlanner.Sample(1000, centerX = 0.9f, centerY = 0.6f)
        ))
        assertFalse(AutoKeyframePlanner.Property.ROTATION in plan.properties)
    }

    @Test fun duplicateTimesAndOutOfRangeSamplesAreIgnored() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(-1),
            AutoKeyframePlanner.Sample(0),
            AutoKeyframePlanner.Sample(0, centerX = 0.9f),
            AutoKeyframePlanner.Sample(2000)
        ))
        assertEquals(listOf(0L, 1000L), plan.frames.map { it.timeMs })
    }

    @Test fun emptyAnalysisProducesNoFrames() {
        val plan = AutoKeyframePlanner.create(1000, emptyList())
        assertTrue(plan.frames.isEmpty())
        assertTrue(plan.properties.isEmpty())
    }

    @Test fun detectsForegroundOrientationChangeAndBoundsRotation() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, orientationDegrees = 0f),
            AutoKeyframePlanner.Sample(300, orientationDegrees = 18f),
            AutoKeyframePlanner.Sample(600, orientationDegrees = 35f),
            AutoKeyframePlanner.Sample(1000, orientationDegrees = 48f)
        ))
        assertTrue(AutoKeyframePlanner.Property.ROTATION in plan.properties)
        assertTrue(plan.frames.all { it.rotation in -180..180 })
        assertTrue(plan.frames.any { it.rotation != 0 })
    }

    @Test fun curvedPositionPathWithoutOrientationEvidenceDoesNotInventRotation() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, centerX = 0.1f, centerY = 0.1f),
            AutoKeyframePlanner.Sample(300, centerX = 0.5f, centerY = 0.1f),
            AutoKeyframePlanner.Sample(600, centerX = 0.5f, centerY = 0.6f),
            AutoKeyframePlanner.Sample(1000, centerX = 0.9f, centerY = 0.6f)
        ))
        assertFalse(AutoKeyframePlanner.Property.ROTATION in plan.properties)
    }

    @Test fun changingSceneBrightnessDoesNotAutomaticallyBecomeFade() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, luminance = 0.42f),
            AutoKeyframePlanner.Sample(250, luminance = 0.78f),
            AutoKeyframePlanner.Sample(500, luminance = 0.39f),
            AutoKeyframePlanner.Sample(750, luminance = 0.81f),
            AutoKeyframePlanner.Sample(1000, luminance = 0.44f)
        ))
        assertFalse(AutoKeyframePlanner.Property.OPACITY in plan.properties)
    }

    @Test fun detectsFadeOutFromConsistentLuminanceFall() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, luminance = 0.52f),
            AutoKeyframePlanner.Sample(300, luminance = 0.34f),
            AutoKeyframePlanner.Sample(650, luminance = 0.17f),
            AutoKeyframePlanner.Sample(1000, luminance = 0.03f)
        ))
        assertTrue(AutoKeyframePlanner.Property.OPACITY in plan.properties)
        assertEquals(100, plan.frames.first().opacity)
        assertEquals(0, plan.frames.last().opacity)
    }

    @Test fun silhouetteAxisWraparoundDoesNotInventLargeRotation() {
        val plan = AutoKeyframePlanner.create(1000, listOf(
            AutoKeyframePlanner.Sample(0, orientationDegrees = 89f),
            AutoKeyframePlanner.Sample(500, orientationDegrees = -89f),
            AutoKeyframePlanner.Sample(1000, orientationDegrees = 88f)
        ))
        assertFalse(AutoKeyframePlanner.Property.ROTATION in plan.properties)
    }

    @Test fun generatedKeyframesRespectCallerFrameLimit() {
        val samples = (0..23).map { index ->
            AutoKeyframePlanner.Sample(
                timeMs = index * 100L,
                centerX = 0.2f + index * 0.02f,
                centerY = 0.4f,
                subjectWidth = 0.2f,
                subjectHeight = 0.3f
            )
        }
        val plan = AutoKeyframePlanner.create(2300, samples, maxFrames = 6)
        assertEquals(6, plan.frames.size)
        assertEquals(0L, plan.frames.first().timeMs)
        assertEquals(2300L, plan.frames.last().timeMs)
    }

}
