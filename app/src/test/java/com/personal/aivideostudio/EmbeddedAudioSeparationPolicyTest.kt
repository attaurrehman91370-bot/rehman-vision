package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedAudioSeparationPolicyTest {
    @Test
    fun separatesAudioFromVideoWithInternalManualSplits() {
        assertTrue(EmbeddedAudioSeparationPolicy.shouldSeparate(true, true, true, false))
    }

    @Test
    fun doesNotSeparateAudioForUnsplitVideo() {
        assertFalse(EmbeddedAudioSeparationPolicy.shouldSeparate(true, true, false, false))
    }

    @Test
    fun doesNotSeparateAudioForSeparateImportedVideoClipsWithoutInternalSplits() {
        // Each imported clip is planned independently. Only split markers inside
        // that same source clip may activate the dedicated continuous-audio lane.
        val firstImportedClipHasInternalSplits = false
        val secondImportedClipHasInternalSplits = false

        assertFalse(
            EmbeddedAudioSeparationPolicy.shouldSeparate(
                isVideo = true,
                hasEmbeddedAudio = true,
                hasInternalSplits = firstImportedClipHasInternalSplits,
                muted = false
            )
        )
        assertFalse(
            EmbeddedAudioSeparationPolicy.shouldSeparate(
                isVideo = true,
                hasEmbeddedAudio = true,
                hasInternalSplits = secondImportedClipHasInternalSplits,
                muted = false
            )
        )
    }

    @Test
    fun doesNotExtractAudioFromImagesOrSilentVideos() {
        assertFalse(
            EmbeddedAudioSeparationPolicy.shouldSeparate(
                isVideo = false,
                hasEmbeddedAudio = false,
                hasInternalSplits = true,
                muted = false
            )
        )
        assertFalse(
            EmbeddedAudioSeparationPolicy.shouldSeparate(
                isVideo = true,
                hasEmbeddedAudio = false,
                hasInternalSplits = true,
                muted = false
            )
        )
    }

    @Test
    fun mutedEmbeddedAudioDoesNotCreateAnAudioLane() {
        assertFalse(EmbeddedAudioSeparationPolicy.shouldSeparate(true, true, true, true))
    }
}
