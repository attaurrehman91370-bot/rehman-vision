package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderedMp4VerificationPolicyTest {
    private val video = RenderedMp4VerificationPolicy.Track("video/avc", 10_000_000L, 1920, 1080)
    private val audio = RenderedMp4VerificationPolicy.Track("audio/mp4a-latm", 10_000_000L)

    @Test fun acceptsExpectedVideoAndAudioTracksAndDuration() {
        val result = RenderedMp4VerificationPolicy.verify(
            listOf(video, audio), 0L, 10_000L, 1920, 1080, true, 9_500L, true
        )
        assertNull(result.failure)
        assertEquals(10_000L, result.videoDurationMs)
    }

    @Test fun rejectsMissingVideoTrack() {
        val result = RenderedMp4VerificationPolicy.verify(
            listOf(audio), 10_000L, 10_000L, 1920, 1080, true, 0L, false
        )
        assertEquals("The rendered file has no video track.", result.failure)
    }

    @Test fun rejectsMissingExpectedAudioTrack() {
        val result = RenderedMp4VerificationPolicy.verify(
            listOf(video), 10_000L, 10_000L, 1920, 1080, true, 0L, false
        )
        assertEquals("The rendered file is missing its expected audio track.", result.failure)
    }

    @Test fun rejectsResolutionAndTotalDurationMismatch() {
        val wrongSize = video.copy(width = 1280)
        assertEquals(
            "Export resolution mismatch. Requested 1920×1080, rendered 1280×1080.",
            RenderedMp4VerificationPolicy.verify(
                listOf(wrongSize), 10_000L, 10_000L, 1920, 1080, false, 0L, false
            ).failure
        )

        val wrongDuration = video.copy(durationUs = 30_000_000L)
        val durationFailure = RenderedMp4VerificationPolicy.verify(
            listOf(wrongDuration), 10_000L, 10_000L, 1920, 1080, false, 0L, false
        ).failure.orEmpty()
        assertTrue("Expected duration mismatch details, got: $durationFailure",
            durationFailure.contains("duration mismatch", ignoreCase = true) &&
                durationFailure.contains("10000") && durationFailure.contains("30000"))
    }

    @Test fun usesContainerDurationFallbackWhenTrackDurationIsUnavailable() {
        val unknownDuration = video.copy(durationUs = 0L)
        val result = RenderedMp4VerificationPolicy.verify(
            listOf(unknownDuration), 10_000L, 10_000L, 1920, 1080, false, 0L, false
        )
        assertNull(result.failure)
        assertEquals(10_000L, result.videoDurationMs)
    }

    @Test fun acceptsVideoWithoutAudioWhenProjectHasNoAudio() {
        val result = RenderedMp4VerificationPolicy.verify(
            listOf(video), 0L, 10_000L, 1920, 1080, false, 0L, false
        )
        assertNull(result.failure)
        assertEquals(10_000L, result.videoDurationMs)
    }

    @Test fun rejectsContinuousAudioWithExcessiveDurationDrift() {
        val driftingAudio = audio.copy(durationUs = 12_500_000L)
        val failure = RenderedMp4VerificationPolicy.verify(
            listOf(video, driftingAudio), 10_000L, 10_000L, 1920, 1080, true, 9_500L, true
        ).failure.orEmpty()
        assertTrue(
            "Expected audio/video drift details, got: $failure",
            failure.contains("duration drift", ignoreCase = true) && failure.contains("3000")
        )
    }

    @Test fun rejectsVideoWhenNeitherTrackNorContainerDurationIsAvailable() {
        val unknownDuration = video.copy(durationUs = 0L)
        val result = RenderedMp4VerificationPolicy.verify(
            listOf(unknownDuration), 0L, 10_000L, 1920, 1080, false, 0L, false
        )
        assertEquals("The rendered video duration could not be read.", result.failure)
    }

    @Test fun rejectsTruncatedContinuousAudioTrack() {
        val shortAudio = audio.copy(durationUs = 4_000_000L)
        val audioFailure = RenderedMp4VerificationPolicy.verify(
            listOf(video, shortAudio), 10_000L, 10_000L, 1920, 1080, true, 9_500L, false
        ).failure.orEmpty()
        assertTrue("Expected truncated audio details, got: $audioFailure",
            audioFailure.contains("audio ends too early", ignoreCase = true) &&
                audioFailure.contains("9500") && audioFailure.contains("4000"))
    }
}
