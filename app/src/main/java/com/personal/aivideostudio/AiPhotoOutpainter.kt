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
import java.util.concurrent.Executors
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession

/**
 * Local LaMa inpainting for extending still photos into a selected canvas ratio.
 * The source photo is kept intact; only the empty canvas bands are masked.
 */
internal class AiPhotoOutpainter(context: Context) {
    private val appContext = context.applicationContext
    private val modelFile = File(appContext.filesDir, "models/lama_fp16w.onnx")
    private val modelUrl = "https://huggingface.co/AUXOUT-TEAM/agit-lama-inpainting/resolve/main/lama_fp16w.onnx?download=true"
    private val expectedSha256 = "3000bc2ada170e1a4dc5b1926c9a7cefc3bf66892069cbf7e2a2736cb3ccf84a"
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)

    fun cancelCurrentOperation() { cancelled.set(true) }

    private fun ensureNotCancelled() {
        if (cancelled.get() || Thread.currentThread().isInterrupted) {
            throw CancellationException("AI extension was cancelled.")
        }
    }

    fun modelReady(): Boolean = modelFile.isFile && modelFile.length() == 102527873L

    fun downloadModel(progress: (Int) -> Unit, complete: (Result<File>) -> Unit) {
        cancelled.set(false)
        executor.execute {
            try {
                modelFile.parentFile?.mkdirs()
                if (!modelReady() || sha256(modelFile) != expectedSha256) {
                    modelFile.delete()
                    val temp = File(modelFile.parentFile, "lama_fp16w.onnx.part")
                    URL(modelUrl).openConnection().apply {
                        connectTimeout = 20000
                        readTimeout = 60000
                        getInputStream().use { input ->
                            FileOutputStream(temp).use { output ->
                                val buffer = ByteArray(1024 * 1024)
                                var total = 0L
                                var read: Int
                                while (input.read(buffer).also { read = it } >= 0) {
                                    ensureNotCancelled()
                                    if (read == 0) continue
                                    output.write(buffer, 0, read)
                                    total += read
                                    progress(((total * 100L) / 102527873L).toInt().coerceIn(0, 99))
                                }
                                output.fd.sync()
                            }
                        }
                    }
                    ensureNotCancelled()
                    require(temp.length() == 102527873L) { "Downloaded model size does not match." }
                    require(sha256(temp) == expectedSha256) { "Model checksum verification failed." }
                    check(temp.renameTo(modelFile)) { "Could not install AI model." }
                }
                ensureNotCancelled()
                progress(100)
                complete(Result.success(modelFile))
            } catch (error: Throwable) {
                File(modelFile.parentFile, "lama_fp16w.onnx.part").delete()
                complete(Result.failure(error))
            }
        }
    }

    fun extendPhoto(source: Bitmap, targetRatio: Float): Bitmap {
        ensureNotCancelled()
        require(targetRatio.isFinite() && targetRatio > 0f) { "Invalid canvas ratio." }
        val maxEdge = 1024
        val canvasW: Int
        val canvasH: Int
        if (targetRatio >= 1f) {
            canvasW = maxEdge
            canvasH = (maxEdge / targetRatio).toInt().coerceAtLeast(8)
        } else {
            canvasH = maxEdge
            canvasW = (maxEdge * targetRatio).toInt().coerceAtLeast(8)
        }
        val width = (canvasW / 8 * 8).coerceAtLeast(8)
        val height = (canvasH / 8 * 8).coerceAtLeast(8)
        val fittedScale = minOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val drawW = (source.width * fittedScale).toInt().coerceAtLeast(1)
        val drawH = (source.height * fittedScale).toInt().coerceAtLeast(1)
        val left = (width - drawW) / 2
        val top = (height - drawH) / 2
        val canvasBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
        val canvas = Canvas(canvasBitmap)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(source, null, android.graphics.Rect(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
        val pixels = IntArray(width * height)
        canvasBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val imageData = FloatArray(3 * width * height)
        val maskData = FloatArray(width * height)
        for (y in 0 until height) {
            if (y % 16 == 0) ensureNotCancelled()
            for (x in 0 until width) {
                val index = y * width + x
                val inside = x >= left && x < left + drawW && y >= top && y < top + drawH
                val color = pixels[index]
                imageData[index] = if (inside) Color.red(color) / 255f else 0f
                imageData[width * height + index] = if (inside) Color.green(color) / 255f else 0f
                imageData[2 * width * height + index] = if (inside) Color.blue(color) / 255f else 0f
                maskData[index] = if (inside) 0f else 1f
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
        var generatedCanvas: Bitmap? = null
        try {
            ensureNotCancelled()
            session = environment.createSession(modelFile.absolutePath, options)
            imageTensor = OnnxTensor.createTensor(environment, java.nio.FloatBuffer.wrap(imageData), longArrayOf(1, 3, height.toLong(), width.toLong()))
            maskTensor = OnnxTensor.createTensor(environment, java.nio.FloatBuffer.wrap(maskData), longArrayOf(1, 1, height.toLong(), width.toLong()))
            ensureNotCancelled()
            session!!.run(mapOf("image" to imageTensor!!, "mask" to maskTensor!!)).use { result ->
                ensureNotCancelled()
                @Suppress("UNCHECKED_CAST")
                val output = result[0].value as Array<Array<Array<FloatArray>>>
                val outPixels = IntArray(width * height)
                for (y in 0 until height) {
                    if (y % 16 == 0) ensureNotCancelled()
                    for (x in 0 until width) {
                        val i = y * width + x
                        val red = output[0][0][y][x].toInt().coerceIn(0, 255)
                        val green = output[0][1][y][x].toInt().coerceIn(0, 255)
                        val blue = output[0][2][y][x].toInt().coerceIn(0, 255)
                        outPixels[i] = Color.rgb(red, green, blue)
                    }
                }
                generatedCanvas = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                generatedCanvas!!.setPixels(outPixels, 0, width, 0, 0, width, height)
                val sourceRatio = source.width.toFloat() / source.height.toFloat()
                var finalWidth = if (sourceRatio > targetRatio) source.width else (source.height * targetRatio).toInt().coerceAtLeast(1)
                var finalHeight = if (sourceRatio > targetRatio) (source.width / targetRatio).toInt().coerceAtLeast(1) else source.height
                val finalScale = minOf(4096f / finalWidth, 4096f / finalHeight, 1f)
                finalWidth = (finalWidth * finalScale).toInt().coerceAtLeast(8)
                finalHeight = (finalHeight * finalScale).toInt().coerceAtLeast(8)
                val finalBitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888)
                val finalCanvas = Canvas(finalBitmap)
                finalCanvas.drawBitmap(generatedCanvas!!, null, android.graphics.Rect(0, 0, finalWidth, finalHeight), Paint(Paint.FILTER_BITMAP_FLAG))
                val sourceScale = minOf(finalWidth.toFloat() / source.width, finalHeight.toFloat() / source.height)
                val sourceDrawWidth = (source.width * sourceScale).toInt().coerceAtLeast(1)
                val sourceDrawHeight = (source.height * sourceScale).toInt().coerceAtLeast(1)
                val sourceLeft = (finalWidth - sourceDrawWidth) / 2
                val sourceTop = (finalHeight - sourceDrawHeight) / 2
                finalCanvas.drawBitmap(source, null, android.graphics.Rect(sourceLeft, sourceTop, sourceLeft + sourceDrawWidth, sourceTop + sourceDrawHeight), Paint(Paint.FILTER_BITMAP_FLAG))
                generatedCanvas?.recycle()
                generatedCanvas = null
                return finalBitmap
            }
        } finally {
            imageTensor?.close()
            maskTensor?.close()
            session?.close()
            options.close()
            generatedCanvas?.recycle()
        }
        } finally {
            canvasBitmap.recycle()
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
            var count: Int
            while (input.read(buffer).also { count = it } > 0) {
                ensureNotCancelled()
                digest.update(buffer, 0, count)
            }
        }
        ensureNotCancelled()
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
