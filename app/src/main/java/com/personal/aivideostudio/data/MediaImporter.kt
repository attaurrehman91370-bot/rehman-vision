package com.personal.aivideostudio.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.personal.aivideostudio.BitmapDecodeSizing
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Turns picked media into a [Project] draft: total duration and a 16:10 thumbnail. */
class MediaImporter(
    private val context: Context,
    private val thumbsDir: File,
    private val defaultTitle: (String) -> String
) {

    fun import(uris: List<Uri>): Project {
        val resolver = context.contentResolver
        val id = UUID.randomUUID().toString()
        var durationMs = 0L
        var thumbPath: String? = null

        for (uri in uris) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
                // Not every picker grants persistable access; thumbnails are made right now anyway.
            }
            val isVideo = resolver.getType(uri)?.startsWith("video/") == true
            durationMs += if (isVideo) videoDurationMs(uri) else IMAGE_DURATION_MS
            if (thumbPath == null) thumbPath = makeThumbnail(uri, isVideo, id)
        }

        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(now))
        return Project(
            id = id,
            title = defaultTitle(stamp),
            durationMs = durationMs,
            createdAt = now,
            editedAt = now,
            mediaUris = uris.map { it.toString() },
            thumbnailPath = thumbPath
        )
    }

    private fun videoDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    private fun makeThumbnail(uri: Uri, isVideo: Boolean, id: String): String? {
        val source = (if (isVideo) videoFrame(uri) else decodeImage(uri)) ?: return null
        var output: Bitmap? = null
        return try {
            val thumbnail = Bitmap.createBitmap(THUMB_W, THUMB_H, Bitmap.Config.ARGB_8888)
            output = thumbnail
            val targetRatio = THUMB_W.toFloat() / THUMB_H.toFloat()
            val w = source.width
            val h = source.height
            val srcRect = if (w.toFloat() / h.toFloat() > targetRatio) {
                val cropW = (h * targetRatio).toInt()
                val left = (w - cropW) / 2
                Rect(left, 0, left + cropW, h)
            } else {
                val cropH = (w / targetRatio).toInt()
                val top = (h - cropH) / 2
                Rect(0, top, w, top + cropH)
            }
            Canvas(thumbnail).drawBitmap(source, srcRect, Rect(0, 0, THUMB_W, THUMB_H), Paint(Paint.FILTER_BITMAP_FLAG))
            thumbsDir.mkdirs()
            val file = File(thumbsDir, "$id.jpg")
            FileOutputStream(file).use { thumbnail.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            file.absolutePath
        } catch (e: Exception) {
            null
        } finally {
            source.recycle()
            output?.recycle()
        }
    }

    private fun videoFrame(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            fun frameAt(timeUs: Long): Bitmap? {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && width > 0 && height > 0) {
                    val scale = minOf(1f, MAX_VIDEO_FRAME_EDGE.toFloat() / maxOf(width, height))
                    val targetWidth = (width * scale).toInt().coerceAtLeast(1)
                    val targetHeight = (height * scale).toInt().coerceAtLeast(1)
                    return retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetWidth, targetHeight)
                }
                val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
                val edge = maxOf(frame.width, frame.height)
                if (edge <= MAX_VIDEO_FRAME_EDGE) return frame
                val scale = MAX_VIDEO_FRAME_EDGE.toFloat() / edge
                val scaled = Bitmap.createScaledBitmap(
                    frame,
                    (frame.width * scale).toInt().coerceAtLeast(1),
                    (frame.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== frame) frame.recycle()
                return scaled
            }
            frameAt(1_000_000L) ?: frameAt(0L)
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    private fun decodeImage(uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val sample = BitmapDecodeSizing.inSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_EDGE)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val IMAGE_DURATION_MS = 3000L
        private const val THUMB_W = 640
        private const val THUMB_H = 400
        private const val MAX_DECODE_EDGE = 1280
        private const val MAX_VIDEO_FRAME_EDGE = 1280
    }
}
