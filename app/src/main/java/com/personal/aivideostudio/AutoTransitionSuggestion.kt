package com.personal.aivideostudio

internal object AutoTransitionSuggestion {
    /**
     * Chooses a transition for every adjacent clip boundary.
     * When measurements are unavailable or inconclusive, use a restrained
     * Fade rather than leaving an undiscoverable empty boundary.
     * The lightweight analyzer measures luminance and RGB difference only;
     * it does not infer camera motion or subject scale, so it must not guess
     * Slide or Zoom from unsupported signals.
     */
    /**
     * Only return effects that have a distinct implementation in the current
     * preview/export path. Unsupported names and legacy "None"/"Dissolve"
     * values are safely represented as Fade rather than a misleading label.
     */
    fun normalize(name: String?): String = when (name?.trim()?.lowercase()) {
        "fade" -> "Fade"
        "flash" -> "Flash"
        "slide" -> "Slide"
        "zoom" -> "Zoom"
        else -> "Fade"
    }

    fun suggest(luminanceDifference: Float, colorDifference: Float, variation: Int = 0): String {
        val luminance = luminanceDifference.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val color = colorDifference.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f

        return when {
            // A pronounced exposure/luminance jump benefits from a soft fade.
            luminance >= 0.38f -> "Fade"
            // Flash is reserved for very strong changes in both brightness
            // and color, avoiding an aggressive flash on color-only changes.
            luminance >= 0.28f && color >= 0.48f -> "Flash"
            // Moderate overall visual change is better blended than pushed.
            color >= 0.30f || luminance >= 0.18f -> "Fade"
            // Similar or inconclusive frames still receive a subtle,
            // broadly compatible transition instead of an empty boundary.
            else -> "Fade"
        }
    }
}
