package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class IndependentAudioDurationPolicyTest {
    @Test fun musicAndVoiceoverStopAtProjectAudioTimelineNotVisualTail() {
        // A continuous embedded-video audio tail may extend the final still frame,
        // but must not extend separately imported Music or Voiceover.
        assertEquals(10_000L, IndependentAudioDurationPolicy.trackDurationMs(30_000L, true, 10_000L, 0L))
        assertEquals(6_000L, IndependentAudioDurationPolicy.trackDurationMs(30_000L, true, 10_000L, 4_000L))
        assertEquals(6_000L, IndependentAudioDurationPolicy.trackDurationMs(30_000L, false, 10_000L, 4_000L))
    }

    @Test fun nonLoopingAudioCannotExceedItsSourceDuration() {
        assertEquals(2_500L, IndependentAudioDurationPolicy.trackDurationMs(2_500L, false, 10_000L, 1_000L))
    }

    @Test fun clampsOffsetToProjectTimelineAndKeepsSequenceDurationPositive() {
        assertEquals(1L, IndependentAudioDurationPolicy.trackDurationMs(0L, false, 5_000L, 6_000L))
    }
}
