package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionPreviewPlatformPolicyTest {
    @Test
    fun android12And13UseSequentialFallback() {
        assertTrue(TransitionPreviewPlatformPolicy.usesSequentialFallback(31))
        assertTrue(TransitionPreviewPlatformPolicy.usesSequentialFallback(32))
        assertFalse(TransitionPreviewPlatformPolicy.supportsOverlapPreview(31))
        assertFalse(TransitionPreviewPlatformPolicy.supportsOverlapPreview(33))
        assertTrue(TransitionPreviewPlatformPolicy.usesSequentialFallback(33))
        assertTrue(TransitionPreviewPlatformPolicy.usesSequentialFallback(30))
    }

    @Test
    fun android14AndNewerSupportOverlappingPreview() {
        assertTrue(TransitionPreviewPlatformPolicy.supportsOverlapPreview(34))
        assertTrue(TransitionPreviewPlatformPolicy.supportsOverlapPreview(35))
        assertFalse(TransitionPreviewPlatformPolicy.usesSequentialFallback(34))
    }
}
