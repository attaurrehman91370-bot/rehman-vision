package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioEnvelopeTest {
    @Test fun appliesFadeInAndFadeOut() {
        assertEquals(0f, audioEnvelopeGain(0, 1000, 1000, 5000), 0.001f)
        assertEquals(0.5f, audioEnvelopeGain(500, 1000, 1000, 5000), 0.001f)
        assertEquals(1f, audioEnvelopeGain(2500, 1000, 1000, 5000), 0.001f)
        assertEquals(0.5f, audioEnvelopeGain(4500, 1000, 1000, 5000), 0.001f)
        assertEquals(0f, audioEnvelopeGain(5000, 1000, 1000, 5000), 0.001f)
    }

    @Test fun continuousSplitSourceDoesNotFadeAtAnInternalVideoSplit() {
        val fullSourceDurationMs = 5_000L
        val internalSplitMs = 2_500L
        val beforeSplit = audioEnvelopeGain(internalSplitMs - 1L, 500L, 1_000L, fullSourceDurationMs)
        val afterSplit = audioEnvelopeGain(internalSplitMs + 1L, 500L, 1_000L, fullSourceDurationMs)

        assertEquals(1f, beforeSplit, 0.001f)
        assertEquals(1f, afterSplit, 0.001f)
    }

    @Test fun continuousSplitSourceOnlyFadesOutAtItsActualFinalEnd() {
        val fullSourceDurationMs = 5_000L
        assertEquals(1f, audioEnvelopeGain(3_999L, 0L, 1_000L, fullSourceDurationMs), 0.001f)
        assertEquals(0.5f, audioEnvelopeGain(4_500L, 0L, 1_000L, fullSourceDurationMs), 0.001f)
        assertEquals(0f, audioEnvelopeGain(5_000L, 0L, 1_000L, fullSourceDurationMs), 0.001f)
    }

    @Test fun ducksOnlyInsideSpeechIntervals() {
        val intervals = listOf(1000L to 2000L, 3500L to 4200L)
        assertEquals(1f, audioEnvelopeGain(500, 0, 0, 5000, intervals), 0.001f)
        assertEquals(0.28f, audioEnvelopeGain(1500, 0, 0, 5000, intervals), 0.001f)
        assertEquals(0.28f, audioEnvelopeGain(3800, 0, 0, 5000, intervals), 0.001f)
    }

    @Test fun combinesFadeAndDuckingUsingLowerGain() {
        assertEquals(0.2f, audioEnvelopeGain(200, 1000, 0, 5000, listOf(0L to 500L), 0.2f), 0.001f)
    }
}
