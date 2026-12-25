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

    fun normalize(name: String?): String =
        TransitionCatalog.find(name)?.name ?: TransitionCatalog.legacy("Fade")!!.name

    /**
     * A low-resolution spatial heuristic, not semantic scene understanding.
     * Directional and center/edge change patterns provide limited evidence for
     * Slide and Zoom. Ambiguous patterns deliberately fall back to Fade.
     */
    fun suggest(metrics: VisualMetrics, categoryId: String = "all"): String =
        TransitionCatalog.recommend(metrics, categoryId).name

    private fun safe(value: Float): Float =
        value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
}
