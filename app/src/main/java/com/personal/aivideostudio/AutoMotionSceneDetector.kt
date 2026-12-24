package com.personal.aivideostudio

import kotlin.math.abs

/**
 * Lightweight scene-cut signal for small, uniformly sampled video-frame signatures.
 * Callers should sample sequentially and enforce a minimum interval between cuts.
 */
internal object AutoMotionSceneDetector {
    const val DEFAULT_CHANGE_THRESHOLD = 0.42f

    data class FrameSample(val timestampMs: Long, val signature: IntArray)

    /**
     * Returns source timestamps for detected cuts. Samples are compared in chronological
     * order; minimum spacing suppresses duplicate boundaries from rapid visual flashes.
     */
    fun detectBoundaries(
        samples: List<FrameSample>,
        threshold: Float = DEFAULT_CHANGE_THRESHOLD,
        minimumSpacingMs: Long = 1_000L,
        maximumBoundaries: Int = 80
    ): List<Long> {
        if (!threshold.isFinite() || maximumBoundaries <= 0) return emptyList()
        val ordered = samples.sortedBy { it.timestampMs }
        if (ordered.size < 2) return emptyList()
        val spacing = minimumSpacingMs.coerceAtLeast(0L)
        val result = ArrayList<Long>()
        var previous = ordered.first()
        var lastBoundary = Long.MIN_VALUE
        var suppressNextCandidate = false
        for (index in 1 until ordered.size) {
            val sample = ordered[index]
            val next = ordered.getOrNull(index + 1)
            val timestamp = sample.timestampMs
            val transientFlash = next != null &&
                changeScore(previous.signature, next.signature) < threshold.coerceIn(0f, 1f) * 0.55f
            val candidateSuppressed = suppressNextCandidate || transientFlash
            if (!candidateSuppressed &&
                timestamp > previous.timestampMs &&
                isSceneChange(previous.signature, sample.signature, threshold) &&
                (lastBoundary == Long.MIN_VALUE || timestamp.toDouble() - lastBoundary.toDouble() >= spacing.toDouble())
            ) {
                result.add(timestamp)
                lastBoundary = timestamp
                if (result.size >= maximumBoundaries) break
            }
            suppressNextCandidate = transientFlash
            previous = sample
        }
        return result
    }

    /**
     * Produces bounded, chronological source timestamps for sequential frame analysis.
     * The end timestamp is exclusive; the final sample is clamped to endMs - 1.
     */
    fun sampleTimestamps(
        startMs: Long,
        endMs: Long,
        preferredIntervalMs: Long = 1_000L,
        maximumSamples: Int = 120
    ): List<Long> {
        if (maximumSamples <= 0 || startMs < 0L || endMs <= startMs) return emptyList()
        val duration = endMs - startMs
        val slots = maximumSamples.coerceAtLeast(1)
        val safeInterval = preferredIntervalMs.coerceAtLeast(1L)
        val minimumInterval = duration / slots + if (duration % slots == 0L) 0L else 1L
        val boundedInterval = maxOf(safeInterval, minimumInterval)
        val result = ArrayList<Long>(slots)
        var timestamp = startMs
        while (timestamp < endMs && result.size < slots) {
            result.add(timestamp)
            if (Long.MAX_VALUE - timestamp < boundedInterval) break
            timestamp += boundedInterval
        }
        val lastTimestamp = endMs - 1L
        if (result.isNotEmpty() && result.size < slots && result.last() != lastTimestamp) {
            result.add(lastTimestamp)
        } else if (result.isEmpty()) {
            result.add(startMs)
        }
        return result.distinct()
    }

    fun changeScore(previous: IntArray, current: IntArray): Float {
        if (previous.isEmpty() || previous.size != current.size) return 0f
        var difference = 0L
        for (index in previous.indices) {
            val a = previous[index]
            val b = current[index]
            difference += abs(((a shr 16) and 0xff) - ((b shr 16) and 0xff)).toLong()
            difference += abs(((a shr 8) and 0xff) - ((b shr 8) and 0xff)).toLong()
            difference += abs((a and 0xff) - (b and 0xff)).toLong()
        }
        return (difference.toDouble() / (previous.size * 3.0 * 255.0)).toFloat().coerceIn(0f, 1f)
    }

    fun isSceneChange(
        previous: IntArray,
        current: IntArray,
        threshold: Float = DEFAULT_CHANGE_THRESHOLD
    ): Boolean {
        if (!threshold.isFinite()) return false
        return changeScore(previous, current) >= threshold.coerceIn(0f, 1f)
    }
}
