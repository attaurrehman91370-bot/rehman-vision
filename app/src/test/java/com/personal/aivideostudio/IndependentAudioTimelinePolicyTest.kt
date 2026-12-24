package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndependentAudioTimelinePolicyTest {
    @Test fun trackRemainsSilentBeforeItsProjectOffset() {
        val position = IndependentAudioTimelinePolicy.positionAt(900L, 1_000L, 5_000L, false)
        assertFalse(position.active)
        assertEquals(0L, position.sourcePositionMs)
    }

    @Test fun trackStartsAtSourceZeroAtItsProjectOffset() {
        val position = IndependentAudioTimelinePolicy.positionAt(1_000L, 1_000L, 5_000L, false)
        assertTrue(position.active)
        assertEquals(0L, position.sourcePositionMs)
    }

    @Test fun loopingMusicWrapsWithinItsOwnSourceDuration() {
        val position = IndependentAudioTimelinePolicy.positionAt(7_500L, 1_000L, 3_000L, true)
        assertTrue(position.active)
        assertEquals(500L, position.sourcePositionMs)
    }

    @Test fun nonLoopingVoiceoverStopsAtItsSourceEnd() {
        val position = IndependentAudioTimelinePolicy.positionAt(4_001L, 1_000L, 3_000L, false)
        assertFalse(position.active)
        assertEquals(3_000L, position.sourcePositionMs)
    }

    @Test fun unknownDurationKeepsElapsedSourcePositionUntilPreparedMetadataArrives() {
        val position = IndependentAudioTimelinePolicy.positionAt(2_500L, 500L, 0L, false)
        assertTrue(position.active)
        assertEquals(2_000L, position.sourcePositionMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeProjectPosition() {
        IndependentAudioTimelinePolicy.positionAt(-1L, 0L, 1_000L, false)
    }
}
