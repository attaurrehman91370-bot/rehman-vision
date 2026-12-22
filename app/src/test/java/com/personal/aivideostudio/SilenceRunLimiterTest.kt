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

    @Test fun defaultHalfSecondIsKeptAndOnlyTheExcessIsDropped() {
        val limiter = SilenceRunLimiter(sampleRate = 48_000, channels = 1, keepDurationMs = 500)
        val silence = shortArrayOf(0)
        repeat(24_000) { assertTrue(limiter.shouldKeepFrame(silence)) }
        assertFalse(limiter.shouldKeepFrame(silence))
        assertFalse(limiter.shouldKeepFrame(silence))
    }

    @Test fun customKeepDurationIsHonored() {
        val limiter = SilenceRunLimiter(sampleRate = 1_000, channels = 1, keepDurationMs = 1_250)
        val silence = shortArrayOf(0)
        repeat(1_250) { assertTrue(limiter.shouldKeepFrame(silence)) }
        assertFalse(limiter.shouldKeepFrame(silence))
    }

    @Test fun stereoChannelsAreAnalyzedAsOneFrame() {
        val limiter = SilenceRunLimiter(sampleRate = 1_000, channels = 2, keepDurationMs = 1)
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(0, 0)))
        assertFalse(limiter.shouldKeepFrame(shortArrayOf(0, 0)))
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(8_000, 0)))
    }

    @Test fun resetStartsASeparateQuietRunForTheNextClip() {
        val limiter = SilenceRunLimiter(sampleRate = 1_000, channels = 1, keepDurationMs = 1)
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(0)))
        assertFalse(limiter.shouldKeepFrame(shortArrayOf(0)))
        limiter.reset()
        assertTrue(limiter.shouldKeepFrame(shortArrayOf(0)))
        assertFalse(limiter.shouldKeepFrame(shortArrayOf(0)))
    }
}
