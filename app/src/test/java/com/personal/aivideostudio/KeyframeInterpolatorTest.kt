package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyframeInterpolatorTest {
    private val start = KeyframeInterpolator.Point(0, 100, 0, 10, 0, 100, "Linear")
    private val end = KeyframeInterpolator.Point(1000, 200, 100, 30, 40, 0, "Linear")

    @Test fun emptyPointsReturnNull() {
        assertNull(KeyframeInterpolator.at(emptyList(), 500))
    }

    @Test fun clampsBeforeFirstAndAfterLastKeyframe() {
        assertEquals(100, KeyframeInterpolator.at(listOf(start, end), -50)?.zoom)
        assertEquals(200, KeyframeInterpolator.at(listOf(start, end), 1500)?.zoom)
    }

    @Test fun linearInterpolationMatchesExpectedValues() {
        val value = KeyframeInterpolator.at(listOf(start, end), 500)!!
        assertEquals(150, value.zoom)
        assertEquals(50, value.x)
        assertEquals(20, value.y)
        assertEquals(20, value.rotation)
        assertEquals(50, value.opacity)
    }

    @Test fun easeInAndEaseOutUseTheSameCurveForEveryProperty() {
        val easeIn = KeyframeInterpolator.at(listOf(start.copy(easing = "Ease In"), end), 500)!!
        val easeOut = KeyframeInterpolator.at(listOf(start.copy(easing = "Ease Out"), end), 500)!!
        assertEquals(125, easeIn.zoom)
        assertEquals(175, easeOut.zoom)
        assertEquals(25, easeIn.x)
        assertEquals(75, easeOut.x)
    }

    @Test fun exactKeyframeTimeReturnsExactValues() {
        val value = KeyframeInterpolator.at(listOf(start, end), 1000)!!
        assertEquals(200, value.zoom)
        assertEquals(100, value.x)
        assertEquals(0, value.opacity)
    }

    @Test fun sortedBinarySearchMatchesGeneralInterpolation() {
        val points = listOf(
            start.copy(timeMs = 0),
            end.copy(timeMs = 1000),
            end.copy(timeMs = 2000, zoom = 300)
        )
        for (time in listOf(-1L, 0L, 1L, 250L, 999L, 1000L, 1500L, 2000L, 2500L)) {
            assertEquals(
                "time=$time",
                KeyframeInterpolator.at(points, time),
                KeyframeInterpolator.atSorted(points, time)
            )
        }
    }

    @Test fun sortedInterpolationPreservesLastDuplicateAtExactTime() {
        val firstDuplicate = end.copy(timeMs = 1000, zoom = 180)
        val lastDuplicate = end.copy(timeMs = 1000, zoom = 220)
        val points = listOf(start, firstDuplicate, lastDuplicate)
        assertEquals(220, KeyframeInterpolator.atSorted(points, 1000)?.zoom)
    }

    @Test fun sortedInterpolationHandlesUnsortedInputOnlyThroughGeneralEntryPoint() {
        val points = listOf(end, start)
        assertEquals(
            KeyframeInterpolator.at(points, 500),
            KeyframeInterpolator.atSorted(points.sortedBy { it.timeMs }, 500)
        )
    }
}
