package com.personal.aivideostudio

internal object SplitPreviewAudioPolicy {
    fun useContinuousSourceAudio(hasEmbeddedAudio: Boolean, splitCount: Int): Boolean =
        hasEmbeddedAudio && splitCount > 0

    fun muteVideoPlayer(hasContinuousSourceAudio: Boolean, userMuted: Boolean): Boolean =
        hasContinuousSourceAudio || userMuted

    fun needsResync(driftMs: Long, thresholdMs: Long = 180L): Boolean =
        kotlin.math.abs(driftMs) > thresholdMs
}
