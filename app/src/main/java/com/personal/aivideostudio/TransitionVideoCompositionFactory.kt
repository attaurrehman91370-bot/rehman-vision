package com.personal.aivideostudio

import android.net.Uri
import androidx.media3.common.util.Size
import androidx.media3.common.C
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.Effect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor

/**
 * Builds the production video lanes for overlap transitions.
 *
 * The main sequence retains source audio unless the editor explicitly removes it.
 * Manually split embedded audio is removed from those video items and routed by
 * the editor through a continuous audio-only sequence. Independent Music and
 * Voiceover sequences are composed separately by the editor.
 */
@androidx.media3.common.util.UnstableApi
internal object TransitionVideoCompositionFactory {
    data class SourceSegment(
        val uri: Uri,
        val sourceGroupId: Int,
        val isVideo: Boolean,
        val sourceStartMs: Long,
        val sourceEndMs: Long,
        val durationMs: Long,
        val audioEffects: List<AudioProcessor>,
        val videoEffects: List<Effect>,
        val removeAudio: Boolean,
        val separateAudio: Boolean,
        val playbackSpeed: Float,
        val speedCurve: String,
        val transitionName: String,
        val transitionDurationMs: Long
    )

    data class VideoLanes(
        val sequences: List<EditedMediaItemSequence>,
        val compositorSettings: VideoCompositorSettings
    )

    fun build(
        segments: List<SourceSegment>,
        plan: TransitionTimelinePlanner.Plan,
        tailFrameUri: Uri? = null,
        tailDurationMs: Long = 0L,
        outputSize: Size? = null
    ): VideoLanes {
        require(segments.isNotEmpty()) { "At least one segment is required." }
        require(segments.size == plan.clipTimelineStartsMs.size) {
            "The transition plan must match the exported segment list."
        }
        require(segments.all {
            it.uri != Uri.EMPTY && it.durationMs > 0L &&
                (it.isVideo && it.sourceEndMs > it.sourceStartMs || !it.isVideo)
        }) { "A transition segment has an invalid source range." }
        require(tailDurationMs >= 0L && ((tailDurationMs == 0L && tailFrameUri == null) ||
            (tailDurationMs > 0L && tailFrameUri != null && tailFrameUri != Uri.EMPTY))) {
            "A tail frame URI and positive duration must be supplied together."
        }

        val mainBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
        plan.mainSegments.forEach { planned ->
            val source = segments[planned.clipIndex]
            val overlapOutputMs = planned.sourceStartMs
            val overlapSourceMs = outputToSourceMs(source, overlapOutputMs)
            val sourceStart = if (source.isVideo) source.sourceStartMs + overlapSourceMs else source.sourceStartMs
            val sourceEnd = source.sourceEndMs
            val outputDuration = (source.durationMs - overlapOutputMs).coerceAtLeast(1L)
            mainBuilder.addItem(
                videoItem(
                    source = source,
                    startMs = sourceStart,
                    endMs = sourceEnd,
                    imageDurationMs = outputDuration,
                    effectOffsetMs = overlapOutputMs,
                    removeAudio = source.removeAudio
                )
            )
        } 
        tailFrameUri?.let { uri ->
            val tailImage = MediaItem.Builder()
                .setUri(uri)
                .setImageDurationMs(tailDurationMs)
                .build()
            mainBuilder.addItem(
                EditedMediaItem.Builder(tailImage)
                    .setFrameRate(30)
                    .setRemoveAudio(true)
                    .setEffects(Effects(emptyList(), emptyList()))
                    .build()
            )
        }

        val sequences = mutableListOf(mainBuilder.build())
        if (plan.overlaySegments.isNotEmpty()) {
            val overlayBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO))
            var cursorMs = 0L
            plan.overlaySegments.forEach { planned ->
                require(planned.timelineStartMs >= cursorMs) { "Transition windows must be ordered." }
                val gapMs = planned.timelineStartMs - cursorMs
                if (gapMs > 0L) overlayBuilder.addGap(
                    TransitionTimelinePlanner.millisecondsToMicroseconds(gapMs)
                )
                val source = segments[planned.clipIndex]
                val sourceLength = outputToSourceMs(source, planned.durationMs)
                overlayBuilder.addItem(
                    videoItem(
                        source = source,
                        startMs = source.sourceStartMs,
                        endMs = if (source.isVideo) (source.sourceStartMs + sourceLength).coerceAtMost(source.sourceEndMs) else source.sourceEndMs,
                        imageDurationMs = planned.durationMs,
                        effectOffsetMs = 0L,
                        removeAudio = true
                    )
                )
                cursorMs = planned.timelineEndMs
            }
            sequences.add(overlayBuilder.build())
        }
        return VideoLanes(
            sequences,
            TransitionVideoCompositorSettings(
                plan.transitions,
                plan.overlaySegments.isNotEmpty(),
                outputSize
            )
        )
    }

    private fun outputToSourceMs(source: SourceSegment, outputMs: Long): Long {
        if (!source.isVideo || outputMs <= 0L) return 0L
        return TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
            source.sourceStartMs,
            source.sourceEndMs,
            source.playbackSpeed,
            source.speedCurve,
            outputMs
        )
    }

    private fun videoItem(
        source: SourceSegment,
        startMs: Long,
        endMs: Long,
        imageDurationMs: Long,
        effectOffsetMs: Long,
        removeAudio: Boolean
    ): EditedMediaItem {
        val mediaBuilder = MediaItem.Builder().setUri(source.uri)
        if (source.isVideo) {
            require(endMs > startMs) { "Transition clipping produced an empty video range." }
            mediaBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
        } else {
            mediaBuilder.setImageDurationMs(imageDurationMs.coerceAtLeast(1L))
        }
        val offsetUs = TransitionTimelinePlanner.millisecondsToMicroseconds(effectOffsetMs)
        val effects = source.videoEffects.map { effect ->
            if (effectOffsetMs > 0L && effect is MatrixTransformation) {
                OffsetMatrixTransformation(effect, offsetUs)
            } else effect
        }.toMutableList()
        val speedActive = source.isVideo &&
            (source.playbackSpeed != 1f || source.speedCurve != "None")
        val speedPair = if (speedActive) {
            // Media3 applies SpeedProvider timestamps from this edited item's first
            // frame (time zero). Re-anchor after overlap clipping to the actual source start.
            Effects.createExperimentalSpeedChangingEffect(
                TransitionSpeedTimeline.speedProvider(startMs, source.playbackSpeed, source.speedCurve)
            )
        } else null
        speedPair?.second?.let { effects.add(it) }
        val audioEffects = if (removeAudio) emptyList() else buildList {
            addAll(source.audioEffects)
            speedPair?.first?.let { add(it) }
        }
        return EditedMediaItem.Builder(mediaBuilder.build())
            .setFrameRate(30)
            .setRemoveAudio(removeAudio)
            .setEffects(Effects(audioEffects, effects))
            .build()
    }

    private class OffsetMatrixTransformation(
        private val delegate: MatrixTransformation,
        private val offsetUs: Long
    ) : MatrixTransformation {
        override fun getMatrix(presentationTimeUs: Long) =
            delegate.getMatrix((presentationTimeUs + offsetUs).coerceAtLeast(0L))
    }
}

internal object TransitionCompositorMath {
    data class Presentation(
        val alpha: Float,
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
        val anchorX: Float = 0f,
        val anchorY: Float = 0f
    ) {
        val scale: Float get() = (scaleX + scaleY) * 0.5f
    }

    fun presentationForInput(
        inputId: Int,
        presentationTimeUs: Long,
        windows: List<TransitionTimelinePlanner.TransitionWindow>,
        hasTransitionOverlay: Boolean = true
    ): Presentation {
        if (inputId != 1 || !hasTransitionOverlay) return Presentation(1f)
        val timeMs = presentationTimeUs.coerceAtLeast(0L) / 1_000L
        val window = windows.firstOrNull { timeMs >= it.startMs && timeMs < it.endMs }
            ?: return Presentation(0f)
        val progress = ((timeMs - window.startMs).toFloat() / window.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        val definition = TransitionCatalog.find(window.name) ?: TransitionCatalog.legacy("Fade")!!
        val value = TransitionCatalog.evaluate(definition, progress)
        return Presentation(value.alpha, value.scaleX, value.scaleY, value.anchorX, value.anchorY)
    }

    fun alphaForInput(
        inputId: Int,
        presentationTimeUs: Long,
        windows: List<TransitionTimelinePlanner.TransitionWindow>,
        hasTransitionOverlay: Boolean = true
    ): Float = presentationForInput(inputId, presentationTimeUs, windows, hasTransitionOverlay).alpha
}

@androidx.media3.common.util.UnstableApi
internal class TransitionVideoCompositorSettings(
    private val windows: List<TransitionTimelinePlanner.TransitionWindow>,
    private val hasTransitionOverlay: Boolean,
    private val requestedOutputSize: Size? = null
) : VideoCompositorSettings {
    override fun getOutputSize(inputSizes: MutableList<Size>): Size {
        require(inputSizes.isNotEmpty()) { "The compositor needs at least one video input." }
        val requested = requestedOutputSize
        if (requested != null) {
            require(requested.width > 0 && requested.height > 0) {
                "The requested compositor output size must be positive."
            }
            return requested
        }
        return inputSizes.first()
    }

    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val presentation = TransitionCompositorMath.presentationForInput(
            inputId, presentationTimeUs, windows, hasTransitionOverlay
        )
        return StaticOverlaySettings.Builder()
            .setAlphaScale(presentation.alpha)
            .setScale(presentation.scaleX, presentation.scaleY)
            .setBackgroundFrameAnchor(presentation.anchorX, presentation.anchorY)
            .build()
    }
}
