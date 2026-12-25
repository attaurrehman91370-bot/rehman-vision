package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewPlayerLifecycleTest {
    @Test
    fun playbackIsBlockedUntilResumeAndAfterPause() {
        val lifecycle = PreviewPlayerLifecycle({}, {})
        assertFalse(lifecycle.isPlaybackAllowed())

        lifecycle.onResume()
        assertTrue(lifecycle.isPlaybackAllowed())

        lifecycle.onPause()
        assertFalse(lifecycle.isPlaybackAllowed())
        lifecycle.onStop()
        assertFalse(lifecycle.isPlaybackAllowed())
    }

    @Test
    fun repeatedPauseAndStopOnlyPausePlaybackOncePerResumeCycle() {
        var pauseCalls = 0
        var releaseCalls = 0
        val lifecycle = PreviewPlayerLifecycle(
            pausePlayback = { pauseCalls++ },
            releasePlayback = { releaseCalls++ }
        )

        lifecycle.onResume()
        lifecycle.onPause()
        lifecycle.onStop()
        lifecycle.onPause()
        assertEquals(1, pauseCalls)

        lifecycle.onResume()
        lifecycle.onPause()
        assertEquals(2, pauseCalls)
        assertEquals(0, releaseCalls)
    }

    @Test
    fun destroyPausesIfNeededAndReleasesExactlyOnce() {
        var pauseCalls = 0
        var releaseCalls = 0
        val lifecycle = PreviewPlayerLifecycle(
            pausePlayback = { pauseCalls++ },
            releasePlayback = { releaseCalls++ }
        )

        lifecycle.onResume()
        lifecycle.onDestroy()
        lifecycle.onDestroy()
        lifecycle.onResume()
        lifecycle.onPause()

        assertEquals(1, pauseCalls)
        assertEquals(1, releaseCalls)
        assertTrue(lifecycle.isDestroyed())
        assertFalse(lifecycle.isPlaybackAllowed())
    }

    @Test
    fun destroyAfterPauseDoesNotPauseTwice() {
        var pauseCalls = 0
        var releaseCalls = 0
        val lifecycle = PreviewPlayerLifecycle(
            pausePlayback = { pauseCalls++ },
            releasePlayback = { releaseCalls++ }
        )

        lifecycle.onResume()
        lifecycle.onPause()
        lifecycle.onDestroy()

        assertEquals(1, pauseCalls)
        assertEquals(1, releaseCalls)
    }

    @Test
    fun destroyBeforeFirstResumeStillReleasesExactlyOnce() {
        var pauseCalls = 0
        var releaseCalls = 0
        val lifecycle = PreviewPlayerLifecycle(
            pausePlayback = { pauseCalls++ },
            releasePlayback = { releaseCalls++ }
        )

        lifecycle.onDestroy()
        lifecycle.onDestroy()

        assertEquals(0, pauseCalls)
        assertEquals(1, releaseCalls)
    }
}
