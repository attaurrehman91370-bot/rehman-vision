package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoReframeTrackerTest {
    @Test fun interpolatesBetweenTrackingSamples() {
        val point = AutoReframeTracker.at(
            listOf(AutoReframeTracker.Point(0, 0.2f, 0.4f), AutoReframeTracker.Point(1000, 0.8f, 0.6f)),
            500
        )!!
        assertEquals(0.5f, point.x, 0.0001f)
        assertEquals(0.5f, point.y, 0.0001f)
    }

    @Test fun smoothsLargeCenterJumps() {
        val points = AutoReframeTracker.smooth(
            listOf(AutoReframeTracker.Point(0, 0.2f, 0.5f), AutoReframeTracker.Point(100, 0.8f, 0.5f)),
            0.25f
        )
        assertEquals(0.35f, points[1].x, 0.0001f)
    }

    @Test fun medianFilterRejectsSingleFrameTrackingSpike() {
        val points = AutoReframeTracker.smooth(
            listOf(
                AutoReframeTracker.Point(0, 0.2f, 0.5f),
                AutoReframeTracker.Point(100, 0.95f, 0.5f),
                AutoReframeTracker.Point(200, 0.22f, 0.5f)
            ),
            0.35f
        )
        assertEquals(0.207f, points[1].x, 0.0001f)
    }

    @Test fun cropKeepsSubjectInsideHorizontalCropBounds() {
        val crop = AutoReframeTracker.crop(0.98f, 0.5f, 16f / 9f, 9f / 16f)
        assertEquals(16f / 9f / (9f / 16f), crop.scale, 0.0001f)
        assertEquals(-(crop.scale - 1f), crop.translateX, 0.0001f)
        assertEquals(0f, crop.translateY, 0.0001f)
    }

    @Test fun tallSourceOnlyMovesVerticalCrop() {
        val crop = AutoReframeTracker.crop(0.5f, 0.95f, 9f / 16f, 16f / 9f)
        assertEquals(0f, crop.translateX, 0.0001f)
        assertEquals(-(crop.scale - 1f), crop.translateY, 0.0001f)
    }
    @Test fun noDetectedSubjectPreservesFullSourceFrame() {
        assertEquals(
            null,
            AutoReframeTracker.cropForSubject(null, 16f / 9f, 9f / 16f)
        )
    }

    @Test fun matchingAspectRatiosDoNotCropOrTranslate() {
        val crop = AutoReframeTracker.cropForSubject(
            AutoReframeTracker.Point(0L, 0.9f, 0.1f),
            16f / 9f,
            16f / 9f
        )!!
        assertEquals(1f, crop.scale, 0.0001f)
        assertEquals(0f, crop.translateX, 0.0001f)
        assertEquals(0f, crop.translateY, 0.0001f)
    }

}
