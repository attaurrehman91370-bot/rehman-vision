package com.personal.aivideostudio

internal object ExportSizing {
    fun totalDurationMs(clipDurationsMs: Iterable<Long>): Long {
        var total = 0L
        for (duration in clipDurationsMs) {
            val safeDuration = duration.coerceAtLeast(1L)
            total = if (Long.MAX_VALUE - total < safeDuration) Long.MAX_VALUE else total + safeDuration
        }
        return total.coerceAtLeast(1_000L)
    }

    fun estimatedOutputBytes(durationMs: Long, bitrateBitsPerSecond: Int): Long {
        val estimate = durationMs.coerceAtLeast(1L).toDouble() *
            bitrateBitsPerSecond.coerceAtLeast(1).toDouble() / 8_000.0 * 1.12
        return estimate.coerceAtMost(Long.MAX_VALUE.toDouble()).toLong().coerceAtLeast(1L)
    }
}
