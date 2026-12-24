package com.personal.aivideostudio

/** Produces a small, ordered set of export-frame checkpoints without retaining decoded frames. */
internal object TransitionFrameSamplePolicy {
    fun sampleTimesMs(
        videoDurationMs: Long,
        transitionBoundarySampleTimesMs: List<Long>
    ): List<Long> {
        require(videoDurationMs > 0L) { "Rendered video duration must be positive." }
        val lastValidFrameTimeMs = (videoDurationMs - 1L).coerceAtLeast(0L)
        return (
            listOf(
                0L,
                videoDurationMs / 2L,
                (videoDurationMs - 100L).coerceAtLeast(0L)
            ) + transitionBoundarySampleTimesMs.map {
                it.coerceIn(0L, lastValidFrameTimeMs)
            }
        ).distinct().sorted()
    }
}
