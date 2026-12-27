package com.personal.aivideostudio

/** Produces a small, ordered set of export-frame checkpoints without retaining decoded frames. */
internal object TransitionFrameSamplePolicy {
    private const val MAX_TRANSITION_BOUNDARY_SAMPLES = 24

    fun sampleTimesMs(
        videoDurationMs: Long,
        transitionBoundarySampleTimesMs: List<Long>
    ): List<Long> {
        require(videoDurationMs > 0L) { "Rendered video duration must be positive." }
        val lastValidFrameTimeMs = (videoDurationMs - 1L).coerceAtLeast(0L)
        val boundaryCount = transitionBoundarySampleTimesMs.size
        val sampledBoundaries = if (boundaryCount <= MAX_TRANSITION_BOUNDARY_SAMPLES) {
            transitionBoundarySampleTimesMs
        } else {
            List(MAX_TRANSITION_BOUNDARY_SAMPLES) { sampleIndex ->
                val sourceIndex = sampleIndex.toLong() * (boundaryCount - 1L) /
                    (MAX_TRANSITION_BOUNDARY_SAMPLES - 1L)
                transitionBoundarySampleTimesMs[sourceIndex.toInt()]
            }
        }
        return (
            listOf(
                0L,
                videoDurationMs / 2L,
                (videoDurationMs - 100L).coerceAtLeast(0L)
            ) + sampledBoundaries.map {
                it.coerceIn(0L, lastValidFrameTimeMs)
            }
        ).distinct().sorted()
    }
}
