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
    fun doesNotSeparateAudioForSeparateImportedVideoClips() {
        assertFalse(EmbeddedAudioSeparationPolicy.shouldSeparate(true, true, false, false))
    }

    @Test
    fun doesNotSeparateAudioForImagesOrSilentVideo() {
        assertFalse(EmbeddedAudioSeparationPolicy.shouldSeparate(false, true, true, false))
        assertFalse(EmbeddedAudioSeparationPolicy.shouldSeparate(true, false, true, false))
    }

    @Test
    fun mutedEmbeddedAudioDoesNotCreateAnAudioLane() {
        assertFalse(EmbeddedAudioSeparationPolicy.shouldSeparate(true, true, true, true))
    }
}
