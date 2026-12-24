package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class IndependentAudioTrackPolicyTest {
    @Test fun sourceVideoMuteDoesNotParticipateInIndependentTrackGain() {
        assertEquals(0.8f, IndependentAudioTrackPolicy.gain(false, 0.5f, 0.8f, 1f, false), 0.0001f)
        assertEquals(0.5f, IndependentAudioTrackPolicy.gain(true, 0.5f, 0.8f, 1f, false), 0.0001f)
    }
    @Test fun appliesDuckingOnlyToMusicAndKeepsVoiceoverIndependent() {
        assertEquals(0.224f, IndependentAudioTrackPolicy.gain(false, 0.5f, 0.8f, 1f, true), 0.0001f)
        assertEquals(0.5f, IndependentAudioTrackPolicy.gain(true, 0.5f, 0.8f, 1f, true), 0.0001f)
    }
    @Test fun clampsIndependentTrackGainToSupportedRange() {
        assertEquals(2f, IndependentAudioTrackPolicy.gain(true, 3f, 1f, 1f, false))
        assertEquals(0f, IndependentAudioTrackPolicy.gain(false, 1f, -1f, 1f, false))
    }
}
