package com.personal.aivideostudio

/** Validates MP4 container track metadata before an export can be published. */
internal object RenderedMp4VerificationPolicy {
    data class Track(
        val mimeType: String,
        val durationUs: Long,
        val width: Int = 0,
        val height: Int = 0
    )

    data class Result(val failure: String?, val videoDurationMs: Long)

    fun verify(
        tracks: List<Track>,
        fallbackVideoDurationMs: Long,
        expectedVideoDurationMs: Long,
        expectedWidth: Int,
        expectedHeight: Int,
        expectAudioTrack: Boolean,
        minimumAudioDurationMs: Long,
        verifyContinuousAudioSync: Boolean
    ): Result {
        val video = tracks.filter { it.mimeType.startsWith("video/") }
        val audio = tracks.filter { it.mimeType.startsWith("audio/") }
        if (video.isEmpty()) return Result("The rendered file has no video track.", 0L)
        if (expectAudioTrack && audio.isEmpty()) {
            return Result("The rendered file is missing its expected audio track.", 0L)
        }

        val actualWidth = video.firstNotNullOfOrNull { it.width.takeIf { width -> width > 0 } } ?: 0
        val actualHeight = video.firstNotNullOfOrNull { it.height.takeIf { height -> height > 0 } } ?: 0
        if (actualWidth != expectedWidth || actualHeight != expectedHeight) {
            return Result(
                "Export resolution mismatch. Requested ${expectedWidth}×${expectedHeight}, rendered ${actualWidth}×${actualHeight}.",
                0L
            )
        }

        val trackDurationUs = video.maxOfOrNull { it.durationUs.coerceAtLeast(0L) } ?: 0L
        val actualVideoDurationMs = if (trackDurationUs > 0L) trackDurationUs / 1_000L else fallbackVideoDurationMs
        if (actualVideoDurationMs <= 0L) {
            return Result("The rendered video duration could not be read.", 0L)
        }
        val durationToleranceMs = maxOf(1_500L, expectedVideoDurationMs / 100L)
        if (expectedVideoDurationMs > 0L &&
            kotlin.math.abs(actualVideoDurationMs - expectedVideoDurationMs) > durationToleranceMs
        ) {
            return Result(
                "Rendered duration mismatch. Expected about ${expectedVideoDurationMs} ms, found ${actualVideoDurationMs} ms.",
                actualVideoDurationMs
            )
        }

        if (minimumAudioDurationMs > 0L) {
            val audioDurationUs = audio.maxOfOrNull { it.durationUs.coerceAtLeast(0L) } ?: 0L
            if (audioDurationUs <= 0L) {
                return Result("The continuous embedded audio duration could not be verified.", actualVideoDurationMs)
            }
            val actualAudioDurationMs = audioDurationUs / 1_000L
            if (actualAudioDurationMs + 1_500L < minimumAudioDurationMs) {
                return Result(
                    "The continuous embedded audio ends too early. Expected at least ${minimumAudioDurationMs} ms, found ${actualAudioDurationMs} ms.",
                    actualVideoDurationMs
                )
            }
            if (verifyContinuousAudioSync &&
                !AudioVideoSyncPolicy.isWithinDurationTolerance(minimumAudioDurationMs, actualAudioDurationMs)
            ) {
                val driftMs = AudioVideoSyncPolicy.durationDriftMs(minimumAudioDurationMs, actualAudioDurationMs)
                return Result(
                    "Embedded audio/video duration drift is ${driftMs} ms, exceeding the 1500 ms tolerance.",
                    actualVideoDurationMs
                )
            }
        }
        return Result(null, actualVideoDurationMs)
    }
}
