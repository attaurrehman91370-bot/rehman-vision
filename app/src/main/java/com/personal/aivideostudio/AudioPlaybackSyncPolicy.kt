package com.personal.aivideostudio

/** Guards independent audio playback against stale preparation and timeline drift. */
internal object AudioPlaybackSyncPolicy {
    fun shouldPlay(trackActive: Boolean, previewPlaying: Boolean, lifecycleAllowsPlayback: Boolean): Boolean =
        trackActive && previewPlaying && lifecycleAllowsPlayback

    fun needsResync(currentPositionMs: Long, targetPositionMs: Long, thresholdMs: Long = 180L): Boolean {
        require(thresholdMs >= 0L) { "Sync threshold cannot be negative." }
        val difference = if (currentPositionMs >= targetPositionMs) {
            currentPositionMs - targetPositionMs
        } else {
            targetPositionMs - currentPositionMs
        }
        return difference > thresholdMs
    }
}
