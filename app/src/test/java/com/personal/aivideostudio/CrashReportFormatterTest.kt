package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReportFormatterTest {
    @Test fun redactsPrivateUrisAndPaths() {
        val output = CrashReportFormatter.sanitize("content://media/external/video/42 /storage/emulated/0/DCIM/private.mp4")
        assertFalse(output.contains("content://"))
        assertFalse(output.contains("/storage/emulated"))
        assertTrue(output.contains("<content-uri>"))
        assertTrue(output.contains("<private-path>"))
    }

    @Test fun redactsCredentialLikeValues() {
        val output = CrashReportFormatter.sanitize("token=abc123 password=secret")
        assertFalse(output.contains("abc123"))
        assertFalse(output.contains("password=secret"))
    }

    @Test fun formatsCrashContextAndStackTrace() {
        val report = CrashReportFormatter.format("2026-12-25T12:00:00+0500", "1.2.184 (120184)",
            "14 API 34", "device model", "main", "available=100MB", "clip=2 playing=true",
            IllegalStateException("preview failed"))
        assertTrue(report.contains("Vision Craft Studio diagnostic report"))
        assertTrue(report.contains("Exception: java.lang.IllegalStateException"))
        assertTrue(report.contains("Playback state: clip=2 playing=true"))
        assertTrue(report.contains("preview failed"))
    }
}
