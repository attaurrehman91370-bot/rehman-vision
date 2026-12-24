package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceRemovalSyncPolicyTest {
    @Test fun skipsSilenceRemovalOnEmbeddedVideoAudioToPreserveVideoClock() {
        assertFalse(SilenceRemovalSyncPolicy.shouldApply(SilenceRemovalSyncPolicy.SourceKind.EMBEDDED_VIDEO_AUDIO))
    }
    @Test fun allowsSilenceRemovalOnIndependentMusicAndVoiceoverTracks() {
        assertTrue(SilenceRemovalSyncPolicy.shouldApply(SilenceRemovalSyncPolicy.SourceKind.INDEPENDENT_AUDIO_TRACK))
    }
}
