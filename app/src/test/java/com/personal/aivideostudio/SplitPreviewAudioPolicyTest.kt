package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitPreviewAudioPolicyTest {
    @Test fun continuousAudioIsUsedOnlyForSplitSourcesWithEmbeddedAudio() {
        assertTrue(SplitPreviewAudioPolicy.useContinuousSourceAudio(true, 1))
        assertTrue(SplitPreviewAudioPolicy.useContinuousSourceAudio(true, 4))
        assertFalse(SplitPreviewAudioPolicy.useContinuousSourceAudio(false, 2))
        assertFalse(SplitPreviewAudioPolicy.useContinuousSourceAudio(true, 0))
    }

    @Test fun sourceVideoIsMutedOnlyWhenContinuousAudioOwnsItsSoundOrUserMuted() {
        assertTrue(SplitPreviewAudioPolicy.muteVideoPlayer(true, false))
        assertTrue(SplitPreviewAudioPolicy.muteVideoPlayer(false, true))
        assertFalse(SplitPreviewAudioPolicy.muteVideoPlayer(false, false))
    }

    @Test fun smallClockDriftIsToleratedButLargeDriftIsCorrected() {
        assertFalse(SplitPreviewAudioPolicy.needsResync(180L))
        assertFalse(SplitPreviewAudioPolicy.needsResync(-180L))
        assertTrue(SplitPreviewAudioPolicy.needsResync(181L))
        assertTrue(SplitPreviewAudioPolicy.needsResync(-240L))
    }
}
