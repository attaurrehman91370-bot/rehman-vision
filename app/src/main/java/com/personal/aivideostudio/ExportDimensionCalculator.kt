package com.personal.aivideostudio

internal data class ExportDimensions(val width: Int, val height: Int)

internal object ExportDimensionCalculator {
    fun forAspectRatio(baseSize: Int, requestedRatio: Float): ExportDimensions {
        val safeBase = baseSize.coerceAtLeast(2)
        val ratio = requestedRatio.takeIf { it.isFinite() && it > 0f } ?: (9f / 16f)
        val rawWidth: Int
        val rawHeight: Int
        if (ratio <= 1f) {
            rawWidth = safeBase
            rawHeight = (safeBase / ratio).toInt()
        } else {
            rawHeight = safeBase
            rawWidth = (safeBase * ratio).toInt()
        }
        return ExportDimensions(
            width = ((rawWidth / 2) * 2).coerceAtLeast(2),
            height = ((rawHeight / 2) * 2).coerceAtLeast(2)
        )
    }
}
