package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportTempFileCleanupTest {
    @Test
    fun onlyExpiredOwnedTransitionFramesAreEligible() {
        val now = 100_000_000L
        assertTrue(ExportTempFileCleanup.isExpiredTransitionTail(
            "vcs-transition-tail-123.png", now - 86_400_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredTransitionTail(
            "VisionCraft-final.mp4", now - 90_000_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredTransitionTail(
            "vcs-transition-tail-123.png", now - 1_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredTransitionTail(
            "vcs-transition-tail-123.png", now + 1L, now
        ))
    }

    @Test
    fun onlyExpiredOwnedSilenceTemporaryFilesAreEligible() {
        val now = 100_000_000L
        assertTrue(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "silence-5000.wav.tmp", now - 86_400_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "silence-5000.wav", now - 90_000_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "user-recording.wav.tmp", now - 90_000_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "silence-5000.wav.tmp", now + 1L, now
        ))
    }

    @Test
    fun customAgeThresholdIsRespected() {
        assertFalse(ExportTempFileCleanup.isExpiredTransitionTail(
            "vcs-transition-tail-123.png", 9_500L, 10_000L, 1_000L
        ))
        assertTrue(ExportTempFileCleanup.isExpiredTransitionTail(
            "vcs-transition-tail-123.png", 8_999L, 10_000L, 1_000L
        ))
    }
}
