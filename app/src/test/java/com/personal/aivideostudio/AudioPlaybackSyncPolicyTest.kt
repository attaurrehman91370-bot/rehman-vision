package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPlaybackSyncPolicyTest {
    @Test fun trackStartsOnlyWhenTimelineAndLifecycleAreActive() {
        assertTrue(AudioPlaybackSyncPolicy.shouldPlay(true, true, true))
        assertFalse(AudioPlaybackSyncPolicy.shouldPlay(false, true, true))
        assertFalse(AudioPlaybackSyncPolicy.shouldPlay(true, false, true))
        assertFalse(AudioPlaybackSyncPolicy.shouldPlay(true, true, false))
    }

    @Test fun smallDriftDoesNotTriggerSeek() {
        assertFalse(AudioPlaybackSyncPolicy.needsResync(1_000L, 1_180L))
        assertFalse(AudioPlaybackSyncPolicy.needsResync(1_180L, 1_000L))
    }

    @Test fun driftBeyondThresholdTriggersSeekInEitherDirection() {
        assertTrue(AudioPlaybackSyncPolicy.needsResync(1_000L, 1_181L))
        assertTrue(AudioPlaybackSyncPolicy.needsResync(1_181L, 1_000L))
    }

    @Test fun exactThresholdCanBeCustomized() {
        assertFalse(AudioPlaybackSyncPolicy.needsResync(0L, 250L, 250L))
        assertTrue(AudioPlaybackSyncPolicy.needsResync(0L, 251L, 250L))
    }
}
