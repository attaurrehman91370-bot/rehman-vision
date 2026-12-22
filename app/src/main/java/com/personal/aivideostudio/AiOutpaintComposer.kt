package com.personal.aivideostudio

/**
 * Deterministic pixel compositor for AI outpainting candidates.
 *
 * This class does not judge model quality. The caller supplies candidate weights
 * from a separately validated policy. Pixels outside [fillMask] are copied
 * byte-for-byte from [originalPixels].
 */
internal object AiOutpaintComposer {

    internal data class Candidate(
        val pixels: IntArray,
        val weight: Float = 1f,
        /** Optional per-pixel confidence map in [0, 1], with one entry per pixel. */
        val confidence: FloatArray? = null,
    )

    /**
     * Blends candidate outputs only inside the fill mask.
     *
     * All arrays use Android ARGB_8888 packed Int pixels. Candidate confidence
     * maps are treated as relative weights, not calibrated probabilities.
     */
    fun blend(
        originalPixels: IntArray,
        fillMask: BooleanArray,
        candidates: List<Candidate>,
    ): IntArray {
        require(originalPixels.isNotEmpty()) { "Image must contain pixels." }
        require(fillMask.size == originalPixels.size) { "Mask dimensions do not match image." }
        require(candidates.isNotEmpty()) { "At least one candidate is required." }
        candidates.forEachIndexed { index, candidate ->
            require(candidate.pixels.size == originalPixels.size) {
                "Candidate $index dimensions do not match image."
            }
            require(candidate.weight.isFinite() && candidate.weight > 0f) {
                "Candidate $index weight must be finite and positive."
            }
            candidate.confidence?.let { confidence ->
                require(confidence.size == originalPixels.size) {
                    "Candidate $index confidence dimensions do not match image."
                }
                require(confidence.all { it.isFinite() && it >= 0f }) {
                    "Candidate $index confidence values must be finite and non-negative."
                }
            }
        }

        val output = originalPixels.copyOf()
        for (pixelIndex in fillMask.indices) {
            if (!fillMask[pixelIndex]) continue

            var totalWeight = 0.0
            var alpha = 0.0
            var red = 0.0
            var green = 0.0
            var blue = 0.0

            candidates.forEach { candidate ->
                val confidence = candidate.confidence?.get(pixelIndex) ?: 1f
                val effectiveWeight = candidate.weight * confidence
                if (effectiveWeight <= 0f) return@forEach
                val color = candidate.pixels[pixelIndex]
                totalWeight += effectiveWeight
                alpha += ((color ushr 24) and 0xff) * effectiveWeight
                red += ((color ushr 16) and 0xff) * effectiveWeight
                green += ((color ushr 8) and 0xff) * effectiveWeight
                blue += (color and 0xff) * effectiveWeight
            }

            require(totalWeight > 0.0) {
                "No candidate has positive confidence for masked pixel $pixelIndex."
            }
            val a = (alpha / totalWeight).toInt().coerceIn(0, 255)
            val r = (red / totalWeight).toInt().coerceIn(0, 255)
            val g = (green / totalWeight).toInt().coerceIn(0, 255)
            val b = (blue / totalWeight).toInt().coerceIn(0, 255)
            output[pixelIndex] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return output
    }
}
