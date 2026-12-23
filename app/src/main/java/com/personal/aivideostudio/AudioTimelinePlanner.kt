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

    private fun checkedAdd(left: Long, right: Long): Long {
        require(left >= 0L && right >= 0L && left <= Long.MAX_VALUE - right) {
            "The combined audio timeline duration exceeds the supported time range."
        }
        return left + right
    }
}
