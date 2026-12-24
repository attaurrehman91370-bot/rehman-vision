package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewLoadGuardTest {
    @Test
    fun newerClipLoadInvalidatesCallbacksFromPreviousClip() {
        val guard = PreviewLoadGuard()
        val first = guard.begin()
        assertTrue(guard.isCurrent(first))

        val second = guard.begin()
        assertFalse(guard.isCurrent(first))
        assertTrue(guard.isCurrent(second))
    }

    @Test
    fun repeatedSeekInvalidatesEarlierPendingPreparationCallback() {
        val guard = PreviewLoadGuard()
        val initialSeek = guard.begin()
        val latestSeek = guard.begin()

        assertFalse(guard.isCurrent(initialSeek))
        assertTrue(guard.isCurrent(latestSeek))
    }
}
