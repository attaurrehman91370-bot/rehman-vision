package com.personal.aivideostudio

import android.net.Uri
import androidx.media3.common.util.Size
import androidx.media3.common.C
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.common.MediaItem

/**
 * Isolated video-only Media3 prototype. It is deliberately not wired into EditorActivity:
 * source-audio alignment and preview parity must be solved before production integration.
 */
@androidx.media3.common.util.UnstableApi
internal object TransitionVideoCompositionFactory {
    fun build(
        clipUris: List<Uri>,
        plan: TransitionTimelinePlanner.Plan
    ): Composition {
        require(plan.mainSegments.isNotEmpty()) { "At least one clip is required." }
        require(plan.mainSegments.all { it.clipIndex in clipUris.indices }) {
            "The transition plan references a missing clip."
        }
        require(plan.overlaySegments.all { it.clipIndex in clipUris.indices }) {
            "The transition overlay references a missing clip."
        }

        val mainBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO))
        plan.mainSegments.forEach { segment ->
            mainBuilder.addItem(videoOnlyItem(clipUris[segment.clipIndex], segment.sourceStartMs, segment.sourceEndMs))
        }
        val sequences = mutableListOf(mainBuilder.build())

        if (plan.overlaySegments.isNotEmpty()) {
            val overlayBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO))
            var cursorMs = 0L
            plan.overlaySegments.forEach { segment ->
                require(segment.timelineStartMs >= cursorMs) { "Transition overlay windows must be ordered." }
                val gapMs = segment.timelineStartMs - cursorMs
                if (gapMs > 0L) overlayBuilder.addGap(gapMs * 1_000L)
                overlayBuilder.addItem(videoOnlyItem(clipUris[segment.clipIndex], segment.sourceStartMs, segment.sourceEndMs))
                cursorMs = segment.timelineEndMs
            }
            sequences.add(overlayBuilder.build())
        }

        return Composition.Builder(sequences)
            .setVideoCompositorSettings(TransitionVideoCompositorSettings(plan.transitions))
            .build()
    }

    private fun videoOnlyItem(uri: Uri, startMs: Long, endMs: Long): EditedMediaItem {
        require(startMs >= 0L && endMs > startMs) { "Invalid source clip range." }
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()
        return EditedMediaItem.Builder(mediaItem).setRemoveAudio(true).build()
    }
}

@androidx.media3.common.util.UnstableApi
internal class TransitionVideoCompositorSettings(
    private val windows: List<TransitionTimelinePlanner.TransitionWindow>
) : VideoCompositorSettings {
    override fun getOutputSize(inputSizes: MutableList<Size>): Size {
        require(inputSizes.isNotEmpty()) { "The compositor needs at least one video input." }
        return inputSizes.first()
    }

    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val alpha = TransitionCompositorMath.alphaForInput(inputId, presentationTimeUs, windows)
        return StaticOverlaySettings.Builder().setAlphaScale(alpha).build()
    }
}

internal object TransitionCompositorMath {
    fun alphaForInput(
        inputId: Int,
        presentationTimeUs: Long,
        windows: List<TransitionTimelinePlanner.TransitionWindow>
    ): Float {
        if (inputId == 0) return 1f
        if (inputId != 1) return 0f
        val timeMs = presentationTimeUs.coerceAtLeast(0L) / 1_000L
        val window = windows.firstOrNull { timeMs >= it.startMs && timeMs < it.endMs } ?: return 0f
        if (window.durationMs <= 0L) return 0f
        return ((timeMs - window.startMs).toFloat() / window.durationMs.toFloat()).coerceIn(0f, 1f)
    }
}
