package com.personal.aivideostudio

internal object AutoTransitionSuggestion {
    /**
     * Chooses only effects supported by the measured boundary difference.
     * A clean/near-identical cut is intentionally left without a transition.
     * The current lightweight analyzer measures luminance and RGB difference;
     * it does not infer camera motion or subject scale, so it must not guess
     * Slide or Zoom from those unsupported signals.
     */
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
            color >= 0.30f || luminance >= 0.18f -> "Dissolve"
            // Do not add motion to a boundary without evidence that it helps.
            else -> "None"
        }
    }
}
