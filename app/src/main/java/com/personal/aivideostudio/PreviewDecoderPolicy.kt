package com.personal.aivideostudio

/**
 * Keeps editor preview decoding predictable on devices with limited decoder
 * instances. Media3 owns codec allocation and release; the editor owns one
 * active ExoPlayer preview at a time and enables decoder fallback.
 */
internal object PreviewDecoderPolicy {
    fun decoderFallbackEnabled(): Boolean = true

    fun maxConcurrentPreviewVideoDecoders(): Int = 1
}
