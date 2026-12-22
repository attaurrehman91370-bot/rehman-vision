package com.personal.aivideostudio

internal object AutoTransitionSuggestion {
    private val choices = listOf("Fade", "Dissolve", "Slide", "Zoom", "Flash")

    fun suggest(luminanceDifference: Float, colorDifference: Float, variation: Int = 0): String {
        val base = when {
            luminanceDifference > 0.38f -> "Fade"
            colorDifference > 0.48f -> "Flash"
            colorDifference > 0.30f -> "Dissolve"
            luminanceDifference > 0.18f -> "Slide"
            else -> "Zoom"
        }
        val index = choices.indexOf(base).coerceAtLeast(0)
        return choices[(index + variation.coerceAtLeast(0)) % choices.size]
    }
}
