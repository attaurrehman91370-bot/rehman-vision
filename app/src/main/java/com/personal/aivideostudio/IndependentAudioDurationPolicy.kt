package com.personal.aivideostudio

/** Keeps Music/Voiceover duration on the project timeline, excluding visual-only tails. */
internal object IndependentAudioDurationPolicy {
    fun trackDurationMs(
        sourceDurationMs: Long,
        looping: Boolean,
        projectAudioTimelineDurationMs: Long,
        startOffsetMs: Long
    ): Long {
        require(sourceDurationMs >= 0L) { "Audio source duration cannot be negative." }
        require(projectAudioTimelineDurationMs >= 0L) { "Project audio timeline cannot be negative." }
        require(startOffsetMs >= 0L) { "Audio start offset cannot be negative." }
        val offset = startOffsetMs.coerceIn(0L, projectAudioTimelineDurationMs)
        val remaining = (projectAudioTimelineDurationMs - offset).coerceAtLeast(1L)
        return if (looping) remaining else minOf(sourceDurationMs.coerceAtLeast(1L), remaining).coerceAtLeast(1L)
    }
}
