package com.personal.aivideostudio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Measures decoded PCM without re-encoding the source. The returned linear gain is
 * stored in the project and applied in the preview/export audio mix.
 */
object AudioNormalizer {
    data class Analysis(val gain: Float, val peak: Float, val rms: Float, val samples: Long)

    fun analyze(context: Context, uri: Uri, onProgress: ((Int) -> Unit)? = null): Analysis {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    format = candidate
                    break
                }
            }
            require(track >= 0 && format != null) { "No decodable audio track found." }
            extractor.selectTrack(track)
            decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val durationUs = format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var peak = 0.0
            var sumSquares = 0.0
            var samples = 0L
            var pcmEncoding = 2 // AudioFormat.ENCODING_PCM_16BIT
            var stalled = 0

            while (!outputDone && stalled < 2000) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val input = decoder.getInputBuffer(inputIndex)!!
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                when (val outputIndex = decoder.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = decoder.outputFormat
                        if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> stalled++
                    else -> if (outputIndex >= 0) {
                        stalled = 0
                        val output = decoder.getOutputBuffer(outputIndex)
                        if (output != null && info.size > 0) {
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            val pcm = output.slice().order(ByteOrder.LITTLE_ENDIAN)
                            if (pcmEncoding == 4) {
                                while (pcm.remaining() >= 4) {
                                    val value = pcm.float.toDouble().coerceIn(-1.0, 1.0)
                                    val absolute = kotlin.math.abs(value)
                                    if (absolute > peak) peak = absolute
                                    sumSquares += value * value
                                    samples++
                                }
                            } else {
                                while (pcm.remaining() >= 2) {
                                    val value = pcm.short.toDouble() / 32768.0
                                    val absolute = kotlin.math.abs(value)
                                    if (absolute > peak) peak = absolute
                                    sumSquares += value * value
                                    samples++
                                }
                            }
                        }
                        if (info.presentationTimeUs > 0L) onProgress?.invoke(((info.presentationTimeUs.toDouble() / durationUs) * 100.0).toInt().coerceIn(0, 100))
                        outputDone = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            require(outputDone) {
                "Audio decoding did not reach end-of-stream before the safety timeout."
            }
            require(samples > 0L && peak > 0.00001) { "Audio is silent or could not be decoded." }
            val rms = sqrt(sumSquares / samples)
            val targetRms = 0.12589254 // -18 dBFS, moderate perceived loudness
            val peakCeiling = 0.8912509 // -1 dBFS headroom
            val requested = targetRms / rms
            val peakLimited = peakCeiling / peak
            val gain = requested.coerceAtMost(peakLimited).coerceIn(0.25, 3.0).toFloat()
            return Analysis(gain, peak.toFloat(), rms.toFloat(), samples)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }
}
