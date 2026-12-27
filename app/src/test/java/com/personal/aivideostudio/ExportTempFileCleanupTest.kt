package com.personal.aivideostudio

import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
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
        assertTrue(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "silence-5000.wav", now - 86_400_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "silence-5000.wav", now - 1_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "user-recording.wav.tmp", now - 90_000_000L, now
        ))
        assertFalse(ExportTempFileCleanup.isExpiredOwnedExportTemp(
            "silence-5000.wav.tmp", now + 1L, now
        ))
    }

    @Test
    fun cleanupDeletesOnlyExpiredOwnedTemporaryFiles() {
        val directory = createTempDirectory("vcs-cleanup-test").toFile()
        try {
            val now = 200_000_000L
            val expiredTail = java.io.File(directory, "vcs-transition-tail-1.png").apply {
                writeBytes(byteArrayOf(1))
                setLastModified(now - 86_400_000L)
            }
            val expiredSilenceTemp = java.io.File(directory, "silence-5000.wav.tmp").apply {
                writeBytes(byteArrayOf(1))
                setLastModified(now - 86_400_000L)
            }
            val expiredSilenceWav = java.io.File(directory, "silence-5000.wav").apply {
                writeBytes(byteArrayOf(1))
                setLastModified(now - 86_400_000L)
            }
            val userFile = java.io.File(directory, "user-recording.wav.tmp").apply {
                writeBytes(byteArrayOf(1))
                setLastModified(now - 90_000_000L)
            }
            assertEquals(3, ExportTempFileCleanup.cleanup(directory, now))
            assertFalse(expiredTail.exists())
            assertFalse(expiredSilenceTemp.exists())
            assertFalse(expiredSilenceWav.exists())
            org.junit.Assert.assertTrue(userFile.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun cleanupIsIdempotentAndLeavesFreshOwnedFilesInPlace() {
        val directory = createTempDirectory("vcs-cleanup-repeat-test").toFile()
        try {
            val now = 300_000_000L
            val fresh = java.io.File(directory, "silence-9000.wav.tmp").apply {
                writeBytes(byteArrayOf(1))
                setLastModified(now - 1_000L)
            }
            assertEquals(0, ExportTempFileCleanup.cleanup(directory, now))
            assertTrue(fresh.exists())
            assertEquals(0, ExportTempFileCleanup.cleanup(directory, now))
            assertTrue(fresh.exists())
        } finally {
            directory.deleteRecursively()
        }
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
