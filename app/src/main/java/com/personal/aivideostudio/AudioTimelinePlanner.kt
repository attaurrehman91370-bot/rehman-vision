package com.personal.aivideostudio

/**
 * Builds independent source-audio lanes aligned to the already-planned video timeline.
 *
 * Each returned lane is intended to become its own audio-only Media3 sequence:
 * optional leading silence followed by one clipped source segment. Independent
 * sequences allow adjacent clip audio to overlap during video transitions.
 *
 * This class performs timeline math only. It does not construct Media3 effects,
 * resample audio, or compensate for processors that change output duration.
 */
@androidx.media3.common.util.UnstableApi
internal object AudioTimelinePlanner {
    data class SegmentRequest(
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val timelineStartMs: Long,
        val outputDurationMs: Long,
        val playbackSpeed: Float = 1f,
        val hasAudio: Boolean = true,
        val muted: Boolean = false
    )

    data class ClipAudioRequest(
        val clipIndex: Int,
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val outputDurationMs: Long,
        val playbackSpeed: Float = 1f,
        val hasAudio: Boolean = true,
        val muted: Boolean = false
    )

    data class AudioLane(
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val timelineStartMs: Long,
        val leadingSilenceMs: Long,
        val outputDurationMs: Long,
        val playbackSpeed: Float
    ) {
        val timelineEndMs: Long get() = timelineStartMs + outputDurationMs
    }

    data class Plan(
        val lanes: List<AudioLane>,
        val totalDurationMs: Long,
        val skippedSegmentCount: Int
    )

    fun plan(
        requests: List<SegmentRequest>,
        totalDurationMs: Long
    ): Plan {
        require(totalDurationMs >= 0L) { "Timeline duration cannot be negative." }

        val lanes = ArrayList<AudioLane>(requests.size)
        var skipped = 0
        requests.forEach { request ->
            require(request.sourceStartMs >= 0L) { "Audio source start cannot be negative." }
            require(request.sourceEndMs > request.sourceStartMs) {
                "Audio source end must be after its start."
            }
            require(request.timelineStartMs >= 0L) { "Audio timeline start cannot be negative." }
            require(request.outputDurationMs > 0L) { "Audio output duration must be positive." }
            require(request.playbackSpeed.isFinite() && request.playbackSpeed > 0f) {
                "Audio playback speed must be finite and positive."
            }
            val timelineEnd = checkedAdd(request.timelineStartMs, request.outputDurationMs)
            require(timelineEnd <= totalDurationMs) {
                "Audio segment extends beyond the planned video duration."
            }

            if (!request.hasAudio || request.muted) {
                skipped++
            } else {
                lanes.add(
                    AudioLane(
                        sourceStartMs = request.sourceStartMs,
                        sourceEndMs = request.sourceEndMs,
                        timelineStartMs = request.timelineStartMs,
                        leadingSilenceMs = request.timelineStartMs,
                        outputDurationMs = request.outputDurationMs,
                        playbackSpeed = request.playbackSpeed
                    )
                )
            }
        }
        return Plan(lanes, totalDurationMs, skipped)
    }

    /**
     * Maps source audio for each planned video segment onto the exact clip start
     * calculated by TransitionTimelinePlanner. Clip indices refer to the same
     * ordered segment list used to create that transition plan.
     */
    fun planForTransitionTimeline(
        requests: List<ClipAudioRequest>,
        videoPlan: TransitionTimelinePlanner.Plan
    ): Plan {
        val mapped = requests.map { request ->
            require(request.clipIndex in videoPlan.clipTimelineStartsMs.indices) {
                "Audio request references a missing planned video segment."
            }
            SegmentRequest(
                sourceStartMs = request.sourceStartMs,
                sourceEndMs = request.sourceEndMs,
                timelineStartMs = videoPlan.clipTimelineStartsMs[request.clipIndex],
                outputDurationMs = request.outputDurationMs,
                playbackSpeed = request.playbackSpeed,
                hasAudio = request.hasAudio,
                muted = request.muted
            )
        }
        return plan(mapped, videoPlan.totalDurationMs)
    }


    /**
     * One exported video segment belonging to an imported source clip.
     * Consecutive ranges from the same source are coalesced into one continuous
     * audio lane so transition overlaps never replay the same embedded samples.
     */
    data class SplitSourceSegmentRequest(
        val sourceGroupId: Int,
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val timelineStartMs: Long,
        val outputDurationMs: Long,
        val playbackSpeed: Float = 1f,
        val speedCurve: String = "None",
        val hasAudio: Boolean = true,
        val muted: Boolean = false
    )

    data class ContinuousSourceAudioLane(
        val sourceGroupId: Int,
        val firstSegmentIndex: Int,
        val lastSegmentIndex: Int,
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val timelineStartMs: Long,
        val outputDurationMs: Long,
        val playbackSpeed: Float,
        val speedCurve: String
    ) {
        val timelineEndMs: Long get() = checkedAdd(timelineStartMs, outputDurationMs)
    }

    /**
     * Coalesces adjacent split ranges from the same imported video into a single
     * source read. Timeline starts of later split segments are intentionally not
     * used: transition overlap belongs to the video compositor, not the source
     * audio, and must not duplicate or skip embedded audio samples.
     */
    fun groupContiguousSourceSegments(
        requests: List<SplitSourceSegmentRequest>
    ): List<ContinuousSourceAudioLane> {
        val lastSourceEndByGroup = HashMap<Int, Long>()
        requests.forEach { request ->
            if (request.hasAudio && !request.muted) {
                val previousEnd = lastSourceEndByGroup[request.sourceGroupId]
                require(previousEnd == null || request.sourceStartMs >= previousEnd) {
                    "Embedded audio source ranges overlap or repeat within one imported clip."
                }
                lastSourceEndByGroup[request.sourceGroupId] = request.sourceEndMs
            }
        }

        val lanes = ArrayList<ContinuousSourceAudioLane>()
        var index = 0
        var previousLane: ContinuousSourceAudioLane? = null
        while (index < requests.size) {
            val first = requests[index]
            require(first.sourceGroupId >= 0) { "Source group ID cannot be negative." }
            require(first.sourceStartMs >= 0L && first.sourceEndMs > first.sourceStartMs) {
                "Source audio range is invalid."
            }
            require(first.timelineStartMs >= 0L && first.outputDurationMs > 0L) {
                "Source audio timeline range is invalid."
            }
            require(first.playbackSpeed.isFinite() && first.playbackSpeed > 0f) {
                "Source audio playback speed must be finite and positive."
            }
            if (!first.hasAudio || first.muted) {
                previousLane = null
                index++
                continue
            }

            val contiguousPrevious = previousLane?.takeIf {
                it.sourceGroupId == first.sourceGroupId && it.sourceEndMs == first.sourceStartMs
            }
            val laneTimelineStart = contiguousPrevious?.timelineEndMs ?: first.timelineStartMs
            var lastIndex = index
            var sourceEnd = first.sourceEndMs
            var outputDuration = first.outputDurationMs
            while (lastIndex + 1 < requests.size) {
                val next = requests[lastIndex + 1]
                if (!next.hasAudio || next.muted ||
                    next.sourceGroupId != first.sourceGroupId ||
                    next.sourceStartMs != sourceEnd ||
                    next.playbackSpeed.toBits() != first.playbackSpeed.toBits() ||
                    next.speedCurve != first.speedCurve
                ) break
                require(next.timelineStartMs >= 0L) {
                    "Source audio timeline start cannot be negative."
                }
                require(next.sourceEndMs > next.sourceStartMs) { "Source audio range is invalid." }
                require(next.outputDurationMs > 0L) { "Source audio output duration must be positive." }
                require(outputDuration <= Long.MAX_VALUE - next.outputDurationMs) {
                    "Combined source audio duration exceeds the supported range."
                }
                sourceEnd = next.sourceEndMs
                outputDuration += next.outputDurationMs
                lastIndex++
            }

            val lane = ContinuousSourceAudioLane(
                sourceGroupId = first.sourceGroupId,
                firstSegmentIndex = index,
                lastSegmentIndex = lastIndex,
                sourceStartMs = first.sourceStartMs,
                sourceEndMs = sourceEnd,
                timelineStartMs = laneTimelineStart,
                outputDurationMs = TransitionSpeedTimeline.outputDurationMs(
                    first.sourceStartMs, sourceEnd, first.playbackSpeed, first.speedCurve
                ),
                playbackSpeed = first.playbackSpeed,
                speedCurve = first.speedCurve
            )
            lanes.add(lane)
            previousLane = lane
            index = lastIndex + 1
        }
        return lanes
    }

    /**
     * Returns the visual hold required to keep the final frame visible until all
     * continuous split-source audio lanes have finished.
     */
    fun requiredVideoTailDurationMs(
        videoDurationMs: Long,
        lanes: List<ContinuousSourceAudioLane>
    ): Long {
        require(videoDurationMs >= 0L) { "Video duration cannot be negative." }
        val audioEndMs = lanes.maxOfOrNull { lane ->
            require(lane.timelineStartMs >= 0L && lane.outputDurationMs >= 0L) {
                "Audio lane timeline values cannot be negative."
            }
            checkedAdd(lane.timelineStartMs, lane.outputDurationMs)
        } ?: return 0L
        return (audioEndMs - videoDurationMs).coerceAtLeast(0L)
    }

    private fun checkedAdd(left: Long, right: Long): Long {
        require(left >= 0L && right >= 0L && left <= Long.MAX_VALUE - right) {
            "The combined audio timeline duration exceeds the supported time range."
        }
        return left + right
    }
}

/** Bounded duration check for exports whose only audio source is split embedded video audio. */
internal object AudioVideoSyncPolicy {
    const val DEFAULT_DURATION_TOLERANCE_MS = 1_500L

    fun durationDriftMs(expectedAudioEndMs: Long, actualAudioDurationMs: Long): Long {
        require(expectedAudioEndMs >= 0L) { "Expected audio end cannot be negative." }
        require(actualAudioDurationMs >= 0L) { "Actual audio duration cannot be negative." }
        return if (actualAudioDurationMs >= expectedAudioEndMs) {
            actualAudioDurationMs - expectedAudioEndMs
        } else {
            expectedAudioEndMs - actualAudioDurationMs
        }
    }

    fun isWithinDurationTolerance(
        expectedAudioEndMs: Long,
        actualAudioDurationMs: Long,
        toleranceMs: Long = DEFAULT_DURATION_TOLERANCE_MS
    ): Boolean {
        require(toleranceMs >= 0L) { "Duration tolerance cannot be negative." }
        return durationDriftMs(expectedAudioEndMs, actualAudioDurationMs) <= toleranceMs
    }
}
