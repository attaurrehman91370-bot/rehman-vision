package com.personal.aivideostudio

/** Maps project time to an independent Music/Voiceover source clock. */
internal object IndependentAudioTimelinePolicy {
    data class Position(val active: Boolean, val sourcePositionMs: Long)

    fun positionAt(
        projectPositionMs: Long,
        startOffsetMs: Long,
        sourceDurationMs: Long,
        looping: Boolean
    ): Position {
        require(projectPositionMs >= 0L) { "Project position cannot be negative." }
        require(startOffsetMs >= 0L) { "Audio start offset cannot be negative." }
        require(sourceDurationMs >= 0L) { "Audio source duration cannot be negative." }
        val local = (projectPositionMs - startOffsetMs).coerceAtLeast(0L)
        if (projectPositionMs < startOffsetMs) return Position(false, 0L)
        if (sourceDurationMs == 0L) return Position(true, local)
        if (looping) return Position(true, local % sourceDurationMs)
        if (local >= sourceDurationMs) return Position(false, sourceDurationMs)
        return Position(true, local)
    }
}
