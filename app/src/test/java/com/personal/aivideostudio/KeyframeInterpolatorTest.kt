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
}
