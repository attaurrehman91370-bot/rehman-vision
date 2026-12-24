package com.personal.aivideostudio

/** Peak-white flash envelope shared by incoming and outgoing export boundaries. */
internal object TransitionFlashOverlayPolicy {
    fun alpha(progress: Float, peakAlpha: Float = 0.9f): Float {
        val p = progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val peak = peakAlpha.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        return (1f - kotlin.math.abs(p - 0.5f) * 2f).coerceIn(0f, 1f) * peak
    }
}
