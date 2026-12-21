package com.personal.aivideostudio

import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.ConvolutionFunction1D
import androidx.media3.effect.SeparableConvolution
import kotlin.math.abs

/**
 * A lightweight separable unsharp kernel for export-time video sharpening.
 * The three-tap kernel preserves average brightness while boosting local edges.
 */
@UnstableApi
internal class SharpenEffect(private val amount: Float) : SeparableConvolution() {
    override fun getConvolution(presentationTimeUs: Long): ConvolutionFunction1D {
        val strength = amount.coerceIn(0f, 0.75f)
        return object : ConvolutionFunction1D {
            override fun domainStart(): Float = -1f
            override fun domainEnd(): Float = 1f

            override fun value(samplePosition: Float): Float {
                return if (abs(samplePosition) < 0.5f) {
                    1f + strength
                } else {
                    -strength / 2f
                }
            }
        }
    }
}
