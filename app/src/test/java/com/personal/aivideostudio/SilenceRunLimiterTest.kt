package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceRunLimiterTest {
    @Test fun keepsOnlyConfiguredDurationFromLongQuietRuns() {
        val limiter = SilenceRunLimiter(sampleRate = 10, channels = 1, keepDurationMs = 200)
        val quiet = shortArrayOf(0)
        assertTrue(limiter.shouldKeepFrame(quiet))
        assertTrue(limiter.shouldKeepFrame(quiet))
        assertFalse(limiter.shouldKeepFrame(quiet))
        assertFalse(limiter.shouldKeepFrame(quiet))
    }

    @Test fun preservesShortQuietRunsCompletely() {
        val limiter = SilenceRunLimiter(sampleRate = 10, channels = 1, keepDurationMs = 500)
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(0)))
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(0)))
    }

    @Test fun loudAudioStartsANewQuietRun() {
        val limiter = SilenceRunLimiter(sampleRate = 10, channels = 1, keepDurationMs = 100)
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(0)))
        assertFalse(limiter.shouldKeepFrame(shortArrayOf(0)))
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(12000)))
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(0)))
    }

    @Test fun retainsQuietSamplesAboveSilenceThreshold() {
        val limiter = SilenceRunLimiter(sampleRate = 10, channels = 1, keepDurationMs = 0)
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(1200)))
    }
}
