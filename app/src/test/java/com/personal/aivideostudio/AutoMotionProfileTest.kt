package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMotionProfileTest {
    @Test fun cinematicPushStartsNeutralAndEndsZoomed() {
        val start = AutoMotionProfile.evaluate("Cinematic Push", 0f, 1f)
        val end = AutoMotionProfile.evaluate("Cinematic Push", 1f, 1f)
        assertEquals(1f, start.scale, 0.0001f)
        assertTrue(end.scale > start.scale)
    }

    @Test fun panMovesAcrossTheFrame() {
        val start = AutoMotionProfile.evaluate("Pan Left", 0f, 1f)
        val end = AutoMotionProfile.evaluate("Pan Left", 1f, 1f)
        assertTrue(start.x > end.x)
    }

    @Test fun intensityIsClampedAndStaticDoesNotMove() {
        val low = AutoMotionProfile.evaluate("Cinematic Push", 0.5f, -5f)
        val high = AutoMotionProfile.evaluate("Cinematic Push", 0.5f, 5f)
        val fixed = AutoMotionProfile.evaluate("Static", 0.5f, 1f)
        assertEquals(1f, low.scale, 0.0001f)
        assertTrue(high.scale > low.scale)
        assertEquals(AutoMotionProfile.Transform(1f, 0f, 0f, 0f), fixed)
    }

    @Test fun exposesProfessionalMotionStyles() {
        assertTrue(AutoMotionProfile.styles.size >= 12)
        assertTrue(AutoMotionProfile.styles.contains("Ken Burns"))
        assertTrue(AutoMotionProfile.styles.contains("Subtle Handheld"))
    }
}
