package com.personal.aivideostudio

internal object SplitPreviewAudioPolicy {
    fun canReuseSourcePlayer(
        existingUri: String?,
        existingClipIndex: Int,
        requestedUri: String,
        requestedClipIndex: Int
    ): Boolean = existingUri == requestedUri && existingClipIndex == requestedClipIndex

    fun useContinuousSourceAudio(hasEmbeddedAudio: Boolean, splitCount: Int): Boolean =
        hasEmbeddedAudio && splitCount > 0

    fun muteVideoPlayer(hasContinuousSourceAudio: Boolean, userMuted: Boolean): Boolean =
        hasContinuousSourceAudio || userMuted

    fun needsResync(driftMs: Long, thresholdMs: Long = 180L): Boolean =
        driftMs > thresholdMs || driftMs < -thresholdMs

    fun clipFadeFactor(
        positionMs: Long,
        sourceStartMs: Long,
        sourceEndMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long
    ): Float {
        val duration = (sourceEndMs - sourceStartMs).coerceAtLeast(1L)
        val elapsed = (positionMs - sourceStartMs).coerceAtLeast(0L)
        var factor = 1f
        if (fadeInMs > 0L && elapsed < fadeInMs) {
            factor = (elapsed.toFloat() / fadeInMs).coerceIn(0f, 1f)
        }
        if (fadeOutMs > 0L && elapsed > duration - fadeOutMs) {
            factor = minOf(factor, ((duration - elapsed).toFloat() / fadeOutMs).coerceIn(0f, 1f))
        }
        return factor
    }
}
