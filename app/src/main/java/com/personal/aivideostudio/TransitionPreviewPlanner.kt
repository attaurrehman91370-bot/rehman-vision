package com.personal.aivideostudio

/**
 * Source-time overlap math for the editor's dual-decoder preview.
 * The outgoing decoder reaches the split point at the end of the overlap;
 * the incoming decoder starts at the split point and advances by one overlap.
 */
@androidx.media3.common.util.UnstableApi
internal object TransitionPreviewPlanner {
    data class Overlap(
        val durationMs: Long,
        val sourceSpanMs: Long,
        val transitionStartSourceMs: Long,
        val incomingStartSourceMs: Long
    )

    fun plan(
        sourceStartMs: Long,
        boundarySourceMs: Long,
        sourceEndMs: Long,
        playbackSpeed: Float,
        requestedDurationMs: Long,
        speedCurve: String = "None"
    ): Overlap? {
        if (sourceStartMs < 0L || boundarySourceMs <= sourceStartMs ||
            sourceEndMs <= boundarySourceMs || !playbackSpeed.isFinite() ||
            playbackSpeed <= 0f
        ) return null
        val speed = playbackSpeed.coerceIn(0.2f, 8f)
        val leftDurationMs = TransitionSpeedTimeline.outputDurationMs(
            sourceStartMs, boundarySourceMs, speed, speedCurve
        )
        val rightDurationMs = TransitionSpeedTimeline.outputDurationMs(
            boundarySourceMs, sourceEndMs, speed, speedCurve
        )
        val durationMs = minOf(
            requestedDurationMs.coerceIn(50L, 3_000L),
            leftDurationMs / 2L,
            rightDurationMs / 2L
        )
        if (durationMs <= 0L) return null
        val sourceSpanMs = TransitionSpeedTimeline.sourceSpanForTrailingOutputDurationMs(
            sourceStartMs, boundarySourceMs, speed, speedCurve, durationMs
        ).coerceAtLeast(1L)
        return Overlap(
            durationMs = durationMs,
            sourceSpanMs = sourceSpanMs,
            transitionStartSourceMs = boundarySourceMs - sourceSpanMs,
            incomingStartSourceMs = boundarySourceMs
        )
    }

    fun progressAtSourceTime(overlap: Overlap, outgoingSourcePositionMs: Long): Float =
        ((outgoingSourcePositionMs - overlap.transitionStartSourceMs).toFloat() /
            overlap.sourceSpanMs.toFloat()).coerceIn(0f, 1f)
}
