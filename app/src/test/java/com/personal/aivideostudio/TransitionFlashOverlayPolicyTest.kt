package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionFlashOverlayPolicyTest {
    @Test fun whiteFlashPeaksAtTheMiddleAndIsAbsentAtBothEdges() {
        assertEquals(0f, TransitionFlashOverlayPolicy.alpha(0f), 0f)
        assertEquals(0.9f, TransitionFlashOverlayPolicy.alpha(0.5f), 0.0001f)
        assertEquals(0f, TransitionFlashOverlayPolicy.alpha(1f), 0f)
    }

    @Test fun incomingAndOutgoingProgressUseTheSameSymmetricEnvelope() {
        val checkpoints = listOf(0f, 0.2f, 0.5f, 0.8f, 1f)
        checkpoints.forEach { progress ->
            assertEquals(
                TransitionFlashOverlayPolicy.alpha(progress),
                TransitionFlashOverlayPolicy.alpha(1f - progress),
                0.0001f
            )
        }
    }

    @Test fun invalidProgressAndPeakAlphaAreSafelyBounded() {
        assertEquals(0f, TransitionFlashOverlayPolicy.alpha(Float.NaN), 0f)
        assertEquals(0f, TransitionFlashOverlayPolicy.alpha(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0.5f, TransitionFlashOverlayPolicy.alpha(0.5f, 0.5f), 0.0001f)
        assertEquals(0f, TransitionFlashOverlayPolicy.alpha(0.5f, Float.NaN), 0f)
    }
}
