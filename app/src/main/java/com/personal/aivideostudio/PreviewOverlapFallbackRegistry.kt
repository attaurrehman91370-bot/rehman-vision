package com.personal.aivideostudio

/**
 * Remembers overlap-preview decoder failures for the current media attachment.
 * A failed boundary is rendered with the existing sequential/hard-cut path
 * instead of repeatedly creating a decoder that has already failed.
 */
internal class PreviewOverlapFallbackRegistry {
    private val sequentialFallbackBoundaries = linkedSetOf<String>()

    fun markSequentialFallback(boundaryKey: String) {
        if (boundaryKey.isNotBlank()) sequentialFallbackBoundaries.add(boundaryKey)
    }

    fun usesSequentialFallback(boundaryKey: String): Boolean =
        boundaryKey.isNotBlank() && boundaryKey in sequentialFallbackBoundaries

    fun clear() {
        sequentialFallbackBoundaries.clear()
    }
}
