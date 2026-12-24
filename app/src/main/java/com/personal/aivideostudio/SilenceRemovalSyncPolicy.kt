package com.personal.aivideostudio

/** Silence removal may shorten independent audio, but must not shift embedded video audio. */
internal object SilenceRemovalSyncPolicy {
    enum class SourceKind { EMBEDDED_VIDEO_AUDIO, INDEPENDENT_AUDIO_TRACK }
    fun shouldApply(sourceKind: SourceKind): Boolean =
        sourceKind == SourceKind.INDEPENDENT_AUDIO_TRACK
}
