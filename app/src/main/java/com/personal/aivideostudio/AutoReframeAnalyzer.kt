package com.personal.aivideostudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmenter
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

internal object AutoReframeAnalyzer {
    data class Result(
        val sourceRatio: Float,
        val points: List<AutoReframeTracker.Point>,
        val detectedSubject: Boolean
    )

    fun analyze(
        context: Context,
        uri: Uri,
        segmenter: Segmenter,
        startMs: Long = 0L,
        endMs: Long? = null,
        progress: (Int) -> Unit = {}
    ): Result {
        val type = runCatching { context.contentResolver.getType(uri).orEmpty() }.getOrDefault("")
        val isVideo = when {
            type.startsWith("video/") -> true
            type.startsWith("image/") -> false
            else -> !hasReadableImageDimensions(context, uri)
        }
        return if (isVideo) {
            analyzeVideo(context, uri, segmenter, startMs, endMs, progress)
        } else {
            analyzeImage(context, uri, segmenter, progress)
        }
    }

    private fun hasReadableImageDimensions(context: Context, uri: Uri): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            bounds.outWidth > 0 && bounds.outHeight > 0
        }.getOrDefault(false)
    }

    private fun analyzeImage(
        context: Context,
        uri: Uri,
        segmenter: Segmenter,
        progress: (Int) -> Unit
    ): Result {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Could not read image dimensions." }
        val sample = BitmapDecodeSizing.inSampleSize(bounds.outWidth, bounds.outHeight, MAX_ANALYSIS_EDGE)
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Could not decode the selected image.")
        try {
            val point = try {
                detectCenter(segmenter, bitmap)
            } catch (error: InterruptedException) {
                throw error
            } catch (_: Exception) {
                null
            }
            progress(100)
            return Result(
                bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1),
                point?.let { listOf(AutoReframeTracker.Point(0L, it.first, it.second)) }.orEmpty(),
                point != null
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun analyzeVideo(
        context: Context,
        uri: Uri,
        segmenter: Segmenter,
        startMs: Long,
        endMs: Long?,
        progress: (Int) -> Unit
    ): Result {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            require(width > 0 && height > 0) { "Could not read video dimensions." }
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val ratio = if (rotation % 180 == 90) height.toFloat() / width else width.toFloat() / height
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val from = startMs.coerceIn(0L, duration)
            val to = (endMs ?: duration).coerceIn(from, duration)
            val span = (to - from).coerceAtLeast(1L)
            val count = ceil(span / 1000.0).toInt().coerceIn(2, 24)
            val points = mutableListOf<AutoReframeTracker.Point>()
            for (index in 0 until count) {
                check(!Thread.currentThread().isInterrupted) { "Auto Reframe cancelled." }
                val timeMs = from + (span * index / (count - 1))
                val frame = frameAtTime(retriever, timeMs, width, height)
                if (frame != null) {
                    try {
                        val detected = try {
                            detectCenter(segmenter, frame)
                        } catch (error: InterruptedException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                        detected?.let { (x, y) ->
                            points.add(AutoReframeTracker.Point(timeMs, x, y))
                        }
                    } finally {
                        frame.recycle()
                    }
                }
                progress(((index + 1) * 100 / count).coerceIn(0, 100))
            }
            return Result(ratio, AutoReframeTracker.smooth(points), points.isNotEmpty())
        } finally {
            retriever.release()
        }
    }

    private fun frameAtTime(
        retriever: MediaMetadataRetriever,
        timeMs: Long,
        width: Int,
        height: Int
    ): Bitmap? {
        val timeUs = timeMs * 1_000L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val scale = minOf(1f, MAX_ANALYSIS_EDGE.toFloat() / maxOf(width, height))
            val targetWidth = (width * scale).toInt().coerceAtLeast(1)
            val targetHeight = (height * scale).toInt().coerceAtLeast(1)
            return retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST,
                targetWidth,
                targetHeight
            )
        }
        // API 26 has no scaled-frame API. Downsample immediately so ML Kit never retains
        // a full-resolution frame; the source decode is released before inference begins.
        val source = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: return null
        return try {
            val scale = minOf(1f, MAX_ANALYSIS_EDGE.toFloat() / maxOf(source.width, source.height))
            if (scale >= 1f) source.copy(Bitmap.Config.ARGB_8888, false)
            else Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } finally {
            source.recycle()
        }
    }

    private fun detectCenter(
        segmenter: Segmenter,
        bitmap: Bitmap
    ): Pair<Float, Float>? {
        check(!Thread.currentThread().isInterrupted) { "Auto Reframe cancelled." }
        val mask = Tasks.await(
            segmenter.process(InputImage.fromBitmap(bitmap, 0)),
            30,
            TimeUnit.SECONDS
        )
        val width = mask.width
        val height = mask.height
        if (width <= 0 || height <= 0) return null
        val values = mask.buffer.duplicate().order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        var weightedX = 0.0
        var weightedY = 0.0
        var total = 0.0
        for (y in 0 until height) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Auto Reframe cancelled.")
            for (x in 0 until width) {
                val confidence = values.get(y * width + x).coerceIn(0f, 1f)
                if (confidence >= 0.55f) {
                    weightedX += (x + 0.5) * confidence
                    weightedY += (y + 0.5) * confidence
                    total += confidence
                }
            }
        }
        if (total < width.toDouble() * height * 0.008) return null
        return (weightedX / total / width).toFloat().coerceIn(0f, 1f) to
            (weightedY / total / height).toFloat().coerceIn(0f, 1f)
    }

    private const val MAX_ANALYSIS_EDGE = 640
}
