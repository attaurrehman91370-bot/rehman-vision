package com.personal.aivideostudio

import kotlin.math.abs

/**
 * Lightweight scene-cut signal for small, uniformly sampled video-frame signatures.
 * Callers should sample sequentially and enforce a minimum interval between cuts.
 */
internal object AutoMotionSceneDetector {
    const val DEFAULT_CHANGE_THRESHOLD = 0.42f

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
