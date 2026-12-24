package com.personal.aivideostudio

/** Keeps per-boundary analysis lightweight as project size grows. */
internal object ProjectScalePolicy {
    fun transitionFrameMaxEdge(mediaItemCount: Int): Int = when {
        mediaItemCount >= 500 -> 256
        mediaItemCount >= 100 -> 384
        else -> 512
    }

    fun analysisBatchSize(mediaItemCount: Int): Int = when {
        mediaItemCount >= 500 -> 8
        mediaItemCount >= 100 -> 16
        else -> 32
    }
}
