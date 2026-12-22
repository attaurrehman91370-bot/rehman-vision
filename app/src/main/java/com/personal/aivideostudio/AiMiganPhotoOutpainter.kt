package com.personal.aivideostudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession

/**
 * Optional MI-GAN ONNX photo outpainting candidate.
 * Input polarity follows the published pipeline: 255 = keep, 0 = fill.
 * The source photo is composited back after inference to protect known pixels.
 */
internal class AiMiganPhotoOutpainter(context: Context) {
    private val appContext = context.applicationContext
    private val modelFile = File(appContext.filesDir, "models/migan_pipeline_v2.onnx")
    private val modelUrl = "https://huggingface.co/clickup/migan-onnx/resolve/main/migan_pipeline_v2.onnx?download=true"
    private val expectedBytes = 28079181L
    private val expectedSha256 = "6f1f3530a1a2324b19752018ce756088b07973cda8d7d890034ace5c8a48c40b"
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)

    fun cancelCurrentOperation() { cancelled.set(true) }

    private fun ensureNotCancelled() {
        if (cancelled.get() || Thread.currentThread().isInterrupted) {
            throw CancellationException("MI-GAN photo extension was cancelled.")
        }
    }

    // Keep this check cheap because the editor calls it on the UI thread.
    // Full checksum verification runs on the model executor before reuse/inference.
    fun modelReady(): Boolean = modelFile.isFile && modelFile.length() == expectedBytes

    fun downloadModel(progress: (Int) -> Unit, complete: (Result<File>) -> Unit) {
        cancelled.set(false)
        executor.execute {
            try {
                modelFile.parentFile?.mkdirs()
                val modelVerified = modelReady() &&
                    runCatching { sha256(modelFile) == expectedSha256 }.getOrDefault(false)
                if (!modelVerified) {
                    modelFile.delete()
                    val temp = File(modelFile.parentFile, "migan_pipeline_v2.onnx.part")
                    URL(modelUrl).openConnection().apply {
                        connectTimeout = 20000
                        readTimeout = 60000
                    }.getInputStream().use { input ->
                        FileOutputStream(temp).use { output ->
                            val buffer = ByteArray(1024 * 1024)
                            var total = 0L
                            while (true) {
                                ensureNotCancelled()
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                output.write(buffer, 0, count)
                                total += count
                                progress(((total * 100L) / expectedBytes).toInt().coerceIn(0, 99))
                            }
                            output.fd.sync()
                        }
                    }
                    ensureNotCancelled()
                    require(temp.length() == expectedBytes) { "MI-GAN model size does not match." }
                    require(sha256(temp) == expectedSha256) { "MI-GAN model checksum verification failed." }
                    check(temp.renameTo(modelFile)) { "Could not install MI-GAN model." }
                }
                ensureNotCancelled()
                progress(100)
                complete(Result.success(modelFile))
            } catch (error: Throwable) {
                File(modelFile.parentFile, "migan_pipeline_v2.onnx.part").delete()
                complete(Result.failure(error))
            }
        }
    }

    fun extendPhoto(source: Bitmap, targetRatio: Float): Bitmap {
        ensureNotCancelled()
        require(targetRatio.isFinite() && targetRatio > 0f) { "Invalid canvas ratio." }
        val maxEdge = 1024
        val canvasWidth = if (targetRatio >= 1f) maxEdge else (maxEdge * targetRatio).toInt().coerceAtLeast(8)
        val canvasHeight = if (targetRatio >= 1f) (maxEdge / targetRatio).toInt().coerceAtLeast(8) else maxEdge
        val width = (canvasWidth / 8 * 8).coerceAtLeast(8)
        val height = (canvasHeight / 8 * 8).coerceAtLeast(8)
        val scale = minOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val drawWidth = (source.width * scale).toInt().coerceAtLeast(1)
        val drawHeight = (source.height * scale).toInt().coerceAtLeast(1)
        val left = (width - drawWidth) / 2
        val top = (height - drawHeight) / 2

        val inputBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
        val canvas = Canvas(inputBitmap)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(source, null, android.graphics.Rect(left, top, left + drawWidth, top + drawHeight), Paint(Paint.FILTER_BITMAP_FLAG))
        val argb = IntArray(width * height)
        inputBitmap.getPixels(argb, 0, width, 0, 0, width, height)
        val planeSize = width * height
        val imageBytes = ByteArray(planeSize * 3)
        val maskBytes = ByteArray(planeSize)
        for (y in 0 until height) {
            if (y % 16 == 0) ensureNotCancelled()
            for (x in 0 until width) {
                val i = y * width + x
                val color = argb[i]
                imageBytes[i] = Color.red(color).toByte()
                imageBytes[planeSize + i] = Color.green(color).toByte()
                imageBytes[2 * planeSize + i] = Color.blue(color).toByte()
                val known = x >= left && x < left + drawWidth && y >= top && y < top + drawHeight
                maskBytes[i] = if (known) 255.toByte() else 0.toByte()
            }
        }
        ensureNotCancelled()

        val environment = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        var session: OrtSession? = null
        var imageTensor: OnnxTensor? = null
        var maskTensor: OnnxTensor? = null
        var generated: Bitmap? = null
        try {
            session = environment.createSession(modelFile.absolutePath, options)
            val imageBuffer = java.nio.ByteBuffer.allocateDirect(imageBytes.size).apply { order(java.nio.ByteOrder.nativeOrder()); put(imageBytes); rewind() }
            val maskBuffer = java.nio.ByteBuffer.allocateDirect(maskBytes.size).apply { order(java.nio.ByteOrder.nativeOrder()); put(maskBytes); rewind() }
            imageTensor = OnnxTensor.createTensor(environment, imageBuffer, longArrayOf(1, 3, height.toLong(), width.toLong()), OnnxJavaType.UINT8)
            maskTensor = OnnxTensor.createTensor(environment, maskBuffer, longArrayOf(1, 1, height.toLong(), width.toLong()), OnnxJavaType.UINT8)
            ensureNotCancelled()
            session.run(mapOf("image" to imageTensor!!, "mask" to maskTensor!!)).use { result ->
                ensureNotCancelled()
                val outputTensor = result[0] as OnnxTensor
                val outputBuffer = outputTensor.byteBuffer
                outputBuffer.rewind()
                val generatedPixels = IntArray(planeSize)
                for (y in 0 until height) {
                    if (y % 16 == 0) ensureNotCancelled()
                    for (x in 0 until width) {
                        val i = y * width + x
                        val red = outputBuffer.get(i).toInt() and 0xff
                        val green = outputBuffer.get(planeSize + i).toInt() and 0xff
                        val blue = outputBuffer.get(2 * planeSize + i).toInt() and 0xff
                        generatedPixels[i] = Color.rgb(red, green, blue)
                    }
                }
                generated = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                generated!!.setPixels(generatedPixels, 0, width, 0, 0, width, height)
                val sourceRatio = source.width.toFloat() / source.height
                var finalWidth = if (sourceRatio > targetRatio) source.width else (source.height * targetRatio).toInt().coerceAtLeast(1)
                var finalHeight = if (sourceRatio > targetRatio) (source.width / targetRatio).toInt().coerceAtLeast(1) else source.height
                val finalScale = minOf(4096f / finalWidth, 4096f / finalHeight, 1f)
                finalWidth = (finalWidth * finalScale).toInt().coerceAtLeast(8)
                finalHeight = (finalHeight * finalScale).toInt().coerceAtLeast(8)
                val finalBitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888)
                val finalCanvas = Canvas(finalBitmap)
                finalCanvas.drawBitmap(generated!!, null, android.graphics.Rect(0, 0, finalWidth, finalHeight), Paint(Paint.FILTER_BITMAP_FLAG))
                val sourceScale = minOf(finalWidth.toFloat() / source.width, finalHeight.toFloat() / source.height)
                val sourceW = (source.width * sourceScale).toInt().coerceAtLeast(1)
                val sourceH = (source.height * sourceScale).toInt().coerceAtLeast(1)
                val sourceLeft = (finalWidth - sourceW) / 2
                val sourceTop = (finalHeight - sourceH) / 2
                finalCanvas.drawBitmap(source, null, android.graphics.Rect(sourceLeft, sourceTop, sourceLeft + sourceW, sourceTop + sourceH), Paint(Paint.FILTER_BITMAP_FLAG))
                generated?.recycle()
                generated = null
                return finalBitmap
            }
        } finally {
            imageTensor?.close()
            maskTensor?.close()
            session?.close()
            options.close()
            generated?.recycle()
        }
        } finally {
            inputBitmap.recycle()
        }
    }

    fun close() {
        cancelCurrentOperation()
        executor.shutdownNow()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                ensureNotCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
