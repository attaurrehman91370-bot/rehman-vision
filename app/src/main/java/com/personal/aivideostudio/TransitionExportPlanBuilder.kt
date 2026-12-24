package com.personal.aivideostudio

/** Builds export transition windows from the incoming transition attached to each segment. */
internal object TransitionExportPlanBuilder {
    data class Segment(
        val durationMs: Long,
        val incomingTransitionName: String,
        val incomingTransitionDurationMs: Long
    )

    fun plan(segments: List<Segment>, maxOverlapMs: Long = 3_000L): TransitionTimelinePlanner.Plan {
        val clips = segments.map { TransitionTimelinePlanner.ClipTiming(it.durationMs) }
        val incomingTransitions = segments.drop(1).map { segment ->
            TransitionTimelinePlanner.TransitionRequest(
                segment.incomingTransitionName,
                segment.incomingTransitionDurationMs
            )
        }
        return TransitionTimelinePlanner.plan(clips, incomingTransitions, maxOverlapMs)
    }
}
