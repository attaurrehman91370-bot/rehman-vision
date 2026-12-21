package com.personal.aivideostudio

internal fun audioEnvelopeGain(
    timeMs: Long,
    fadeInMs: Long,
    fadeOutMs: Long,
    totalDurationMs: Long,
    duckIntervals: List<Pair<Long, Long>> = emptyList(),
    duckFactor: Float = 0.28f
): Float {
    var gain = 1f
    if (fadeInMs > 0L && timeMs < fadeInMs) gain = (timeMs.toFloat() / fadeInMs).coerceIn(0f, 1f)
    if (fadeOutMs > 0L && totalDurationMs > 0L && timeMs > totalDurationMs - fadeOutMs) {
        gain = minOf(gain, ((totalDurationMs - timeMs).toFloat() / fadeOutMs).coerceIn(0f, 1f))
    }
    if (duckIntervals.any { timeMs >= it.first && timeMs <= it.second }) gain = minOf(gain, duckFactor.coerceIn(0f, 1f))
    return gain.coerceIn(0f, 1f)
}
