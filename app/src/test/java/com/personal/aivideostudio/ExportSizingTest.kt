package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSizingTest {
    @Test
    fun sixtyClipsCanRepresentTwentyMinutesWithoutDurationCap() {
        val clips = List(60) { 20_000L }
        assertEquals(20L * 60L * 1_000L, ExportSizing.totalDurationMs(clips))
    }

    @Test
    fun twentyMinuteExportEstimateUsesSelectedBitrate() {
        val durationMs = 20L * 60L * 1_000L
        val estimatedBytes = ExportSizing.estimatedOutputBytes(durationMs, 8_000_000)
        assertTrue(estimatedBytes > 1_300_000_000L)
        assertTrue(estimatedBytes < 1_400_000_000L)
    }

    @Test
    fun durationAndSizeEstimatesDoNotOverflowForLargeProjects() {
        assertEquals(Long.MAX_VALUE, ExportSizing.totalDurationMs(listOf(Long.MAX_VALUE, 10L)))
        assertEquals(Long.MAX_VALUE, ExportSizing.estimatedOutputBytes(Long.MAX_VALUE, Int.MAX_VALUE))
    }
}
