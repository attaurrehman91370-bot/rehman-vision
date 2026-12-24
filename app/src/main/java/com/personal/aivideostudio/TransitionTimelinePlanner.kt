package com.personal.aivideostudio

/**
 * Pure timeline math for two-layer video overlap transitions.
 *
 * The main sequence contains each clip's non-overlapped tail. A second sequence
 * contains the incoming head for each transition and is aligned by timelineStartMs.
 * Audio timing is planned separately so embedded split audio and independent
 * Music/Voiceover tracks are not shortened by the visual overlap.
 */
internal object TransitionTimelinePlanner {
    data class ClipTiming(val durationMs: Long)

    data class TransitionRequest(
        val name: String,
        val durationMs: Long
    )

    data class MainTrackSegment(
        val clipIndex: Int,
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val timelineStartMs: Long
    ) {
        val durationMs: Long get() = sourceEndMs - sourceStartMs
        val timelineEndMs: Long get() = timelineStartMs + durationMs
    }

    data class OverlaySegment(
        val clipIndex: Int,
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val timelineStartMs: Long
    ) {
        val durationMs: Long get() = sourceEndMs - sourceStartMs
        val timelineEndMs: Long get() = timelineStartMs + durationMs
    }

    data class TransitionWindow(
        val boundaryIndex: Int,
        val name: String,
        val startMs: Long,
        val endMs: Long
    ) {
        val durationMs: Long get() = endMs - startMs
    }

    const val DEFAULT_AUTO_TRANSITION_DURATION_MS = 250L
    const val DEFAULT_AUTO_TRANSITION_NAME = "Fade"

    data class Plan(
        val mainSegments: List<MainTrackSegment>,
        val overlaySegments: List<OverlaySegment>,
        val transitions: List<TransitionWindow>,
        val clipTimelineStartsMs: List<Long>,
        val totalDurationMs: Long,
        /** Boundaries where even a 1 ms overlap cannot fit within both clips and the configured limit. */
        val untransitionableBoundaryIndices: List<Int>
    )

    /** Keeps short image clips at least 1 ms in both export and timeline offsets. */
    fun imageOutputDurationMs(sourceDurationMs: Long, playbackSpeed: Float): Long {
        require(sourceDurationMs > 0L) { "Image duration must be positive." }
        require(playbackSpeed.isFinite() && playbackSpeed > 0f) { "Playback speed must be finite and positive." }
        return (sourceDurationMs / playbackSpeed.coerceIn(0.2f, 8f)).toLong().coerceAtLeast(1L)
    }

    fun plan(
        clips: List<ClipTiming>,
        requests: List<TransitionRequest>,
        maxOverlapMs: Long = 3_000L
    ): Plan {
        require(clips.all { it.durationMs > 0L }) { "Clip durations must be positive." }
        require(maxOverlapMs >= 0L) { "Maximum overlap cannot be negative." }
        if (clips.isEmpty()) {
            return Plan(emptyList(), emptyList(), emptyList(), emptyList(), 0L, emptyList())
        }

        val untransitionableBoundaries = ArrayList<Int>()
        val overlaps = List((clips.size - 1).coerceAtLeast(0)) { boundary ->
            val requested = requests.getOrNull(boundary)?.durationMs
                ?.takeIf { it > 0L }
                ?: DEFAULT_AUTO_TRANSITION_DURATION_MS
            val overlap = minOf(
                requested,
                maxOverlapMs,
                clips[boundary].durationMs / 2L,
                clips[boundary + 1].durationMs / 2L
            )
            if (overlap == 0L) untransitionableBoundaries.add(boundary)
            overlap
        }

        val clipStarts = ArrayList<Long>(clips.size)
        var clipStart = 0L
        clips.forEachIndexed { index, clip ->
            clipStarts.add(clipStart)
            if (index < overlaps.size) {
                clipStart = checkedAdd(clipStart, clip.durationMs - overlaps[index])
            }
        }
        val totalDuration = checkedAdd(clipStart, clips.last().durationMs)

        val mainSegments = ArrayList<MainTrackSegment>(clips.size)
        var mainCursor = 0L
        clips.forEachIndexed { index, clip ->
            val incomingOverlap = if (index == 0) 0L else overlaps[index - 1]
            val segment = MainTrackSegment(
                clipIndex = index,
                sourceStartMs = incomingOverlap,
                sourceEndMs = clip.durationMs,
                timelineStartMs = mainCursor
            )
            mainSegments.add(segment)
            mainCursor = checkedAdd(mainCursor, segment.durationMs)
        }

        val overlays = ArrayList<OverlaySegment>()
        val windows = ArrayList<TransitionWindow>()
        overlaps.forEachIndexed { boundary, overlap ->
            if (overlap > 0L) {
                val incomingClip = boundary + 1
                val start = clipStarts[incomingClip]
                overlays.add(
                    OverlaySegment(
                        clipIndex = incomingClip,
                        sourceStartMs = 0L,
                        sourceEndMs = overlap,
                        timelineStartMs = start
                    )
                )
                windows.add(
                    TransitionWindow(
                        boundaryIndex = boundary,
                        name = normalizeTransitionName(requests.getOrNull(boundary)?.name),
                        startMs = start,
                        endMs = checkedAdd(start, overlap)
                    )
                )
            }
        }

        check(mainCursor == totalDuration) { "Main sequence duration does not match planned duration." }
        check(windows.zipWithNext().all { (a, b) -> a.endMs <= b.startMs }) {
            "Transition windows overlap."
        }

        return Plan(mainSegments, overlays, windows, clipStarts, totalDuration, untransitionableBoundaries)
    }

    /**
     * Returns three decodable-frame checkpoints per transition window. The caller
     * processes them sequentially, so validation memory remains bounded.
     */
    fun transitionBoundarySampleTimesMs(transitions: List<TransitionWindow>): List<Long> =
        transitions.flatMap { window ->
            if (window.endMs <= window.startMs) {
                emptyList()
            } else {
                listOf(
                    window.startMs,
                    window.startMs + (window.endMs - window.startMs) / 2L,
                    window.endMs - 1L
                )
            }
        }.filter { it >= 0L }.distinct().sorted()

    /** Converts non-negative millisecond values to Media3 microseconds without overflow. */
    fun millisecondsToMicroseconds(milliseconds: Long): Long {
        require(milliseconds >= 0L) { "Timeline time cannot be negative." }
        require(milliseconds <= Long.MAX_VALUE / 1_000L) {
            "Timeline time exceeds the supported Media3 microsecond range."
        }
        return milliseconds * 1_000L
    }

    private fun normalizeTransitionName(name: String?): String =
        TransitionCatalog.find(name)?.name ?: DEFAULT_AUTO_TRANSITION_NAME

    private fun checkedAdd(left: Long, right: Long): Long {
        require(left >= 0L && right >= 0L && left <= Long.MAX_VALUE - right) {
            "The combined timeline duration exceeds the supported time range."
        }
        return left + right
    }
}
