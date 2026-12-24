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
}
