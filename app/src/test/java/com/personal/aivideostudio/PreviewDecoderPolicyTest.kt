package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewDecoderPolicyTest {
    @Test
    fun decoderFallbackIsEnabledForDeviceCodecCompatibility() {
        assertTrue(PreviewDecoderPolicy.decoderFallbackEnabled())
    }

    @Test
    fun editorUsesOnlyOnePrimaryVideoDecoderAtATime() {
        assertEquals(1, PreviewDecoderPolicy.maxConcurrentPreviewVideoDecoders())
    }
}
