package com.personal.aivideostudio

/** Platform gate for overlapping SurfaceView preview composition. */
internal object TransitionPreviewPlatformPolicy {
    const val OVERLAP_PREVIEW_MIN_SDK = 34

    fun supportsOverlapPreview(sdkInt: Int): Boolean =
        sdkInt >= OVERLAP_PREVIEW_MIN_SDK

    fun usesSequentialFallback(sdkInt: Int): Boolean =
        !supportsOverlapPreview(sdkInt)
}
