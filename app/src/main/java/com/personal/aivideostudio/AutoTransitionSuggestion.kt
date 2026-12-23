package com.personal.aivideostudio

internal object AutoTransitionSuggestion {
    data class VisualMetrics(
        val luminanceDifference: Float,
        val colorDifference: Float,
        val horizontalChange: Float,
        val verticalChange: Float,
        val centerChange: Float,
        val edgeChange: Float
    )

    fun normalize(name: String?): String = when (name?.trim()?.lowercase()) {
        "fade" -> "Fade"
        "flash" -> "Flash"
        "slide" -> "Slide"
        "zoom" -> "Zoom"
        else -> "Fade"
    }

    /**
     * A low-resolution spatial heuristic, not semantic scene understanding.
     * Directional and center/edge change patterns provide limited evidence for
     * Slide and Zoom. Ambiguous patterns deliberately fall back to Fade.
     */
    fun suggest(metrics: VisualMetrics): String {
        val luma = safe(metrics.luminanceDifference)
        val color = safe(metrics.colorDifference)
        val horizontal = safe(metrics.horizontalChange)
        val vertical = safe(metrics.verticalChange)
        val center = safe(metrics.centerChange)
        val edge = safe(metrics.edgeChange)

        if (luma >= 0.30f && color >= 0.42f) return "Flash"
        if (luma >= 0.38f) return "Fade"

        val directionalMax = maxOf(horizontal, vertical)
        val directionalMin = minOf(horizontal, vertical)
        if (directionalMax >= 0.24f && directionalMax >= directionalMin * 1.45f) {
            return "Slide"
        }
        if (center >= 0.24f && edge >= 0.12f && center >= edge * 1.5f) return "Zoom"
        return "Fade"
    }

    private fun safe(value: Float): Float =
        value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
}
