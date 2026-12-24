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
    @Test fun internalSplitDoesNotRestartTheSourceFadeInEnvelope() {
        val gainAtSplit = SplitPreviewAudioPolicy.clipFadeFactor(
            positionMs = 5_000L,
            sourceStartMs = 1_000L,
            sourceEndMs = 9_000L,
            fadeInMs = 1_000L,
            fadeOutMs = 1_000L
        )
        assertTrue(gainAtSplit == 1f)
    }

    @Test fun continuousSourceFadesOnlyAtItsActualTrimBoundaries() {
        assertTrue(SplitPreviewAudioPolicy.clipFadeFactor(1_500L, 1_000L, 9_000L, 1_000L, 1_000L) == 0.5f)
        assertTrue(SplitPreviewAudioPolicy.clipFadeFactor(8_500L, 1_000L, 9_000L, 1_000L, 1_000L) == 0.5f)
    }

    @Test fun continuousAudioPlayerReuseRequiresSameImportedClipInstance() {
        assertTrue(SplitPreviewAudioPolicy.canReuseSourcePlayer("content://video/1", 2, "content://video/1", 2))
        assertFalse(SplitPreviewAudioPolicy.canReuseSourcePlayer("content://video/1", 2, "content://video/1", 3))
        assertFalse(SplitPreviewAudioPolicy.canReuseSourcePlayer("content://video/1", 2, "content://video/2", 2))
        assertFalse(SplitPreviewAudioPolicy.canReuseSourcePlayer(null, -1, "content://video/1", 2))
    }

}
