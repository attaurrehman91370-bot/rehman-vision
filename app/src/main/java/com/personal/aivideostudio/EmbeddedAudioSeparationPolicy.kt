package com.personal.aivideostudio

/**
 * Keeps embedded source audio independent only when a video has been manually
 * split internally. Separate imported clips and still images keep their normal
 * audio handling and do not trigger extraction.
 */
internal object EmbeddedAudioSeparationPolicy {
    fun shouldSeparate(
        isVideo: Boolean,
        hasEmbeddedAudio: Boolean,
        hasInternalSplits: Boolean,
        muted: Boolean
    ): Boolean = isVideo && hasEmbeddedAudio && hasInternalSplits && !muted
}
