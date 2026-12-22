package com.personal.aivideostudio

internal object AutoTransitionSuggestion {
    private fun baseChoice(luminanceDifference: Float, colorDifference: Float): String {
        val luminance = luminanceDifference.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val color = colorDifference.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        return when {
            luminance > 0.38f -> "Fade"
            color > 0.48f -> "Flash"
            color > 0.30f -> "Dissolve"
            luminance > 0.18f -> "Slide"
            else -> "Zoom"
        }
    }

    fun suggest(luminanceDifference: Float, colorDifference: Float, variation: Int = 0): String {
        val base = baseChoice(luminanceDifference, colorDifference)
        // Regeneration offers visually related alternatives instead of cycling blindly
        // (which could turn a calm cut into an abrupt flash).
        val alternatives = when (base) {
            "Fade" -> listOf("Fade", "Dissolve", "Slide")
            "Flash" -> listOf("Flash", "Fade", "Dissolve")
            "Dissolve" -> listOf("Dissolve", "Fade", "Slide")
            "Slide" -> listOf("Slide", "Dissolve", "Zoom")
            else -> listOf("Zoom", "Slide", "Dissolve")
        }
        return alternatives[Math.floorMod(variation, alternatives.size)]
    }
}
