package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewOverlapFallbackRegistryTest {
    @Test
    fun failedBoundaryUsesSequentialFallback() {
        val registry = PreviewOverlapFallbackRegistry()

        registry.markSequentialFallback("clip:0")

        assertTrue(registry.usesSequentialFallback("clip:0"))
    }

    @Test
    fun failureAtOneBoundaryDoesNotDisableOtherBoundaries() {
        val registry = PreviewOverlapFallbackRegistry()

        registry.markSequentialFallback("clip:0")

        assertTrue(registry.usesSequentialFallback("clip:0"))
        assertFalse(registry.usesSequentialFallback("clip:1"))
    }

    @Test
    fun clearingMediaAttachmentFailuresAllowsOverlapToRetry() {
        val registry = PreviewOverlapFallbackRegistry()
        registry.markSequentialFallback("split:0:1200")

        registry.clear()

        assertFalse(registry.usesSequentialFallback("split:0:1200"))
    }

    @Test
    fun blankBoundaryKeysAreIgnored() {
        val registry = PreviewOverlapFallbackRegistry()

        registry.markSequentialFallback("")

        assertFalse(registry.usesSequentialFallback(""))
    }
}
