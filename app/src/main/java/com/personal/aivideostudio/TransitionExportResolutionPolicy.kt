package com.personal.aivideostudio

/** Pure output sizing and bitrate policy shared by export setup and regression tests. */
internal object TransitionExportResolutionPolicy {
    data class OutputSize(
        val width: Int,
        val height: Int,
        val targetBitrate: Int
    )

    fun resolve(resolution: String, aspectRatio: Float): OutputSize {
        require(aspectRatio.isFinite() && aspectRatio > 0f) {
            "Output aspect ratio must be finite and positive."
        }
        val (baseSize, bitrate) = when (resolution) {
            "480p" -> 480 to 1_500_000
            "720p" -> 720 to 4_000_000
            "4K" -> 2_160 to 35_000_000
            else -> 1_080 to 8_000_000
        }
        val rawWidth: Int
        val rawHeight: Int
        if (aspectRatio <= 1f) {
            rawWidth = baseSize
            rawHeight = (baseSize / aspectRatio).toInt()
        } else {
            rawHeight = baseSize
            rawWidth = (baseSize * aspectRatio).toInt()
        }
        return OutputSize(
            width = rawWidth.coerceAtLeast(2) and -2,
            height = rawHeight.coerceAtLeast(2) and -2,
            targetBitrate = bitrate
        )
    }
}
