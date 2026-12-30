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
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/** Low-resolution, sequential content analysis for Auto Keyframe. */
internal object AutoKeyframeAnalyzer {
    fun analyze(
        context: Context,
        uri: Uri,
        segmenter: Segmenter,
        startMs: Long,
        endMs: Long,
        progress: (Int) -> Unit = {}
    ): List<AutoKeyframePlanner.Sample> {
        val mime = runCatching { context.contentResolver.getType(uri).orEmpty() }.getOrDefault("")
        val isVideo = when {
            mime.startsWith("video/") -> true
            mime.startsWith("image/") -> false
            else -> runCatching {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(context, uri)
                        (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0) > 0 &&
                            (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0) > 0
                    } finally { retriever.release() }
                }
            }.getOrDefault(false)
        }
        return if (isVideo) analyzeVideo(context, uri, segmenter, startMs, endMs, progress)
        else analyzeImage(context, uri, segmenter, progress)
    }

    private fun analyzeImage(
        context: Context,
        uri: Uri,
        segmenter: Segmenter,
        progress: (Int) -> Unit
    ): List<AutoKeyframePlanner.Sample> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Could not read selected image dimensions." }
        val sampleSize = BitmapDecodeSizing.inSampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sampleSize })
        } ?: error("Could not decode selected image.")
        try {
            val sample = inspectFrame(bitmap, segmenter, 0L)
            progress(100)
            return listOf(sample)
        } finally {
            bitmap.recycle()
        }
    }

    private fun analyzeVideo(
        context: Context,
        uri: Uri,
        segmenter: Segmenter,
        startMs: Long,
        endMs: Long,
        progress: (Int) -> Unit
    ): List<AutoKeyframePlanner.Sample> {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            require(width > 0 && height > 0) { "Could not read selected video dimensions." }
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val from = startMs.coerceIn(0L, duration)
            val to = endMs.coerceIn(from, duration)
            val span = (to - from).coerceAtLeast(1L)
            val count = ceil(span / 1000.0).toInt().coerceIn(2, MAX_SAMPLES)
            val result = ArrayList<AutoKeyframePlanner.Sample>(count)
            val motionTracker = MotionTracker()
            for (index in 0 until count) {
                check(!Thread.currentThread().isInterrupted) { "Auto Keyframe analysis cancelled." }
                val time = from + span * index / (count - 1)
                val frame = decodeFrame(retriever, time, width, height) ?: error("Could not decode a video frame.")
                try {
                    val motion = motionTracker.update(frame)
                    result.add(inspectFrame(frame, segmenter, time - from, motion))
                } finally {
                    frame.recycle()
                }
                progress((index + 1) * 100 / count)
            }
            return result
        } finally {
            retriever.release()
        }
    }

    private fun decodeFrame(
        retriever: MediaMetadataRetriever,
        timeMs: Long,
        width: Int,
        height: Int
    ): Bitmap? {
        val timeUs = timeMs.coerceAtLeast(0L) * 1_000L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val ratio = minOf(1f, MAX_EDGE.toFloat() / maxOf(width, height))
            return retriever.getScaledFrameAtTime(
                timeUs, MediaMetadataRetriever.OPTION_CLOSEST,
                (width * ratio).toInt().coerceAtLeast(1),
                (height * ratio).toInt().coerceAtLeast(1)
            )
        }
        val source = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: return null
        val ratio = minOf(1f, MAX_EDGE.toFloat() / maxOf(source.width, source.height))
        if (ratio >= 1f) return source
        return try {
            Bitmap.createScaledBitmap(
                source,
                (source.width * ratio).toInt().coerceAtLeast(1),
                (source.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } finally {
            source.recycle()
        }
    }

    private fun inspectFrame(
        bitmap: Bitmap,
        segmenter: Segmenter,
        timeMs: Long,
        motion: MotionRegion? = null
    ): AutoKeyframePlanner.Sample {
        check(!Thread.currentThread().isInterrupted) { "Auto Keyframe analysis cancelled." }
        val mask = Tasks.await(
            segmenter.process(InputImage.fromBitmap(bitmap, 0)),
            30,
            TimeUnit.SECONDS
        )
        val maskWidth = mask.width
        val maskHeight = mask.height
        var minX = maskWidth
        var minY = maskHeight
        var maxX = -1
        var maxY = -1
        var total = 0.0
        var sumX = 0.0
        var sumY = 0.0
        var sumXX = 0.0
        var sumYY = 0.0
        var sumXY = 0.0
        var foregroundCount = 0
        val values = mask.buffer.duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (y in 0 until maskHeight) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Auto Keyframe analysis cancelled.")
            for (x in 0 until maskWidth) {
                val confidence = values.get(y * maskWidth + x).coerceIn(0f, 1f)
                if (confidence >= SUBJECT_THRESHOLD) {
                    minX = minOf(minX, x); minY = minOf(minY, y)
                    maxX = maxOf(maxX, x); maxY = maxOf(maxY, y)
                    total += confidence
                    val nx = (x + 0.5) / maskWidth
                    val ny = (y + 0.5) / maskHeight
                    sumX += nx; sumY += ny
                    sumXX += nx * nx; sumYY += ny * ny; sumXY += nx * ny
                    foregroundCount++
                }
            }
        }
        val hasSubject = maxX >= minX && maxY >= minY &&
            total >= maskWidth.toDouble() * maskHeight * MIN_SUBJECT_COVERAGE
        val orientation = if (hasSubject && foregroundCount >= 3) {
            val count = foregroundCount.toDouble()
            val covarianceX = sumXX / count - (sumX / count) * (sumX / count)
            val covarianceY = sumYY / count - (sumY / count) * (sumY / count)
            val covarianceXY = sumXY / count - (sumX / count) * (sumY / count)
            Math.toDegrees(0.5 * kotlin.math.atan2(2.0 * covarianceXY, covarianceX - covarianceY)).toFloat()
        } else null
        val centerX = if (hasSubject) (minX + maxX + 1f) / (2f * maskWidth) else motion?.centerX ?: 0.5f
        val centerY = if (hasSubject) (minY + maxY + 1f) / (2f * maskHeight) else motion?.centerY ?: 0.5f
        val subjectWidth = if (hasSubject) (maxX - minX + 1f) / maskWidth else motion?.width ?: 0f
        val subjectHeight = if (hasSubject) (maxY - minY + 1f) / maskHeight else motion?.height ?: 0f
        var brightness = 0.0
        var samples = 0
        for (gy in 0 until LUMA_GRID) for (gx in 0 until LUMA_GRID) {
            val x = ((gx + 0.5f) * bitmap.width / LUMA_GRID).toInt().coerceIn(0, bitmap.width - 1)
            val y = ((gy + 0.5f) * bitmap.height / LUMA_GRID).toInt().coerceIn(0, bitmap.height - 1)
            val color = bitmap.getPixel(x, y)
            brightness += (0.2126 * android.graphics.Color.red(color) +
                0.7152 * android.graphics.Color.green(color) +
                0.0722 * android.graphics.Color.blue(color)) / 255.0
            samples++
        }
        return AutoKeyframePlanner.Sample(
            timeMs = timeMs,
            centerX = centerX.coerceIn(0f, 1f),
            centerY = centerY.coerceIn(0f, 1f),
            subjectWidth = subjectWidth.coerceIn(0f, 1f),
            subjectHeight = subjectHeight.coerceIn(0f, 1f),
            luminance = (brightness / samples.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f),
            orientationDegrees = orientation
        )
    }

    /** Generic foreground-motion fallback for clips without a detectable person. */
    private data class MotionRegion(
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float
    )

    private class MotionTracker {
        private var previous: FloatArray? = null

        fun update(bitmap: Bitmap): MotionRegion? {
            val current = FloatArray(MOTION_GRID * MOTION_GRID)
            for (gy in 0 until MOTION_GRID) for (gx in 0 until MOTION_GRID) {
                val x = ((gx + 0.5f) * bitmap.width / MOTION_GRID).toInt().coerceIn(0, bitmap.width - 1)
                val y = ((gy + 0.5f) * bitmap.height / MOTION_GRID).toInt().coerceIn(0, bitmap.height - 1)
                val color = bitmap.getPixel(x, y)
                current[gy * MOTION_GRID + gx] =
                    (0.2126f * android.graphics.Color.red(color) +
                        0.7152f * android.graphics.Color.green(color) +
                        0.0722f * android.graphics.Color.blue(color)) / 255f
            }
            val prior = previous
            previous = current
            if (prior == null) return null
            var minX = MOTION_GRID
            var minY = MOTION_GRID
            var maxX = -1
            var maxY = -1
            var changed = 0
            for (y in 0 until MOTION_GRID) for (x in 0 until MOTION_GRID) {
                if (kotlin.math.abs(current[y * MOTION_GRID + x] - prior[y * MOTION_GRID + x]) >= MOTION_DIFFERENCE) {
                    changed++
                    minX = minOf(minX, x); minY = minOf(minY, y)
                    maxX = maxOf(maxX, x); maxY = maxOf(maxY, y)
                }
            }
            val fraction = changed.toFloat() / current.size
            // Reject camera cuts, global camera movement and broad lighting changes.
            if (fraction !in MIN_MOTION_FRACTION..MAX_MOTION_FRACTION || maxX < minX || maxY < minY) return null
            return MotionRegion(
                centerX = (minX + maxX + 1f) / (2f * MOTION_GRID),
                centerY = (minY + maxY + 1f) / (2f * MOTION_GRID),
                width = (maxX - minX + 1f) / MOTION_GRID,
                height = (maxY - minY + 1f) / MOTION_GRID
            )
        }
    }

    private const val MOTION_GRID = 24
    private const val MOTION_DIFFERENCE = 0.12f
    private const val MIN_MOTION_FRACTION = 0.01f
    private const val MAX_MOTION_FRACTION = 0.35f
    private const val MAX_EDGE = 640
    private const val MAX_SAMPLES = 24
    private const val LUMA_GRID = 24
    private const val SUBJECT_THRESHOLD = 0.55f
    private const val MIN_SUBJECT_COVERAGE = 0.008
}
