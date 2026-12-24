package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedAudioTrackInspectorTest {
    @Test
    fun identifiesAudioTrackAmongVideoAndMetadataTracks() {
        val inspection = EmbeddedAudioTrackInspector.inspect(
            listOf("video/avc", "application/gyro", "audio/mp4a-latm")
        )

        assertEquals(EmbeddedAudioTrackInspector.Status.AUDIO_PRESENT, inspection.status)
        assertEquals(listOf(2), inspection.audioTrackIndices)
        assertEquals(1, inspection.audioTrackCount)
        assertTrue(inspection.hasAudioTrack)
        assertNull(inspection.failureType)
    }

    @Test
    fun identifiesMultipleEmbeddedAudioTracksWithoutSelectingExternalAudio() {
        val inspection = EmbeddedAudioTrackInspector.inspect(
            listOf("video/hevc", "audio/mp4a-latm", "audio/ac3")
        )

        assertEquals(listOf(1, 2), inspection.audioTrackIndices)
        assertEquals(2, inspection.audioTrackCount)
        assertTrue(inspection.hasAudioTrack)
    }

    @Test
    fun confirmsVideoOnlySourceHasNoAudio() {
        val inspection = EmbeddedAudioTrackInspector.inspect(
            listOf("video/avc", "application/gyro")
        )

        assertEquals(EmbeddedAudioTrackInspector.Status.NO_AUDIO, inspection.status)
        assertTrue(inspection.audioTrackIndices.isEmpty())
        assertFalse(inspection.hasAudioTrack)
    }

    @Test
    fun ignoresNullAndNonAudioMimeTypes() {
        val inspection = EmbeddedAudioTrackInspector.inspect(
            listOf(null, "", "image/jpeg", "VIDEO/AVC")
        )

        assertEquals(EmbeddedAudioTrackInspector.Status.NO_AUDIO, inspection.status)
        assertTrue(inspection.audioTrackIndices.isEmpty())
    }

    @Test
    fun inspectionFailureIsNotReportedAsConfirmedNoAudio() {
        val inspection = EmbeddedAudioTrackInspector.inspectionFailed("SecurityException")

        assertEquals(EmbeddedAudioTrackInspector.Status.INSPECTION_FAILED, inspection.status)
        assertFalse(inspection.hasAudioTrack)
        assertEquals("SecurityException", inspection.failureType)
    }

    @Test
    fun blankFailureTypeIsNotStored() {
        val inspection = EmbeddedAudioTrackInspector.inspectionFailed(" ")

        assertEquals(EmbeddedAudioTrackInspector.Status.INSPECTION_FAILED, inspection.status)
        assertNull(inspection.failureType)
    }

    @Test
    fun failedTrackInspectionBlocksSplitAudioPlanningButNotUnsplitVideo() {
        val failed = EmbeddedAudioTrackInspector.inspectionFailed("SecurityException")
        assertFalse(EmbeddedAudioTrackInspector.canSafelyProcessSplit(failed, true))
        assertTrue(EmbeddedAudioTrackInspector.canSafelyProcessSplit(failed, false))
    }

    @Test
    fun knownAudioAndVideoOnlyResultsAllowSplitPlanning() {
        val audio = EmbeddedAudioTrackInspector.inspect(listOf("video/avc", "audio/mp4a-latm"))
        val silent = EmbeddedAudioTrackInspector.inspect(listOf("video/avc"))
        assertTrue(EmbeddedAudioTrackInspector.canSafelyProcessSplit(audio, true))
        assertTrue(EmbeddedAudioTrackInspector.canSafelyProcessSplit(silent, true))
    }
}
