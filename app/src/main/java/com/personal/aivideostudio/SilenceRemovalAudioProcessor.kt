package com.personal.aivideostudio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.sqrt

/**
 * Keeps the beginning of each quiet run and drops only the excess silence.
 * The processor receives decoded PCM audio during Media3 export.
 */
internal class SilenceRunLimiter(
    sampleRate: Int,
    private val channels: Int,
    keepDurationMs: Int,
    private val silenceThreshold: Float = 0.01f
) {
    private val keepFrames = (sampleRate.coerceAtLeast(1).toLong() *
        keepDurationMs.coerceAtLeast(0) / 1000L)
    private var currentQuietFrames = 0L

    fun shouldKeepFrame(samples: ShortArray): Boolean {
        if (samples.isEmpty()) return true
        var energy = 0.0
        samples.forEach { sample ->
            val normalized = sample / 32768.0
            energy += normalized * normalized
        }
        val rms = sqrt(energy / samples.size)
        if (rms <= silenceThreshold) {
            val keep = currentQuietFrames < keepFrames
            currentQuietFrames++
            return keep
        }
        currentQuietFrames = 0L
        return true
    }

    fun reset() {
        currentQuietFrames = 0L
    }
}

@UnstableApi
internal class SilenceRemovalAudioProcessor(
    private val keepDurationMs: Int
) : BaseAudioProcessor() {
    private var limiter: SilenceRunLimiter? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        limiter = SilenceRunLimiter(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount,
            keepDurationMs
        )
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frameBytes = channels * 2
        if (inputBuffer.remaining() < frameBytes) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val samples = ShortArray(channels)
        while (inputBuffer.remaining() >= frameBytes) {
            for (channel in 0 until channels) samples[channel] = inputBuffer.short
            if (limiter?.shouldKeepFrame(samples) != false) {
                for (sample in samples) output.putShort(sample)
            }
        }
        output.flip()
    }

    @Deprecated("Deprecated Media3 lifecycle callback; required for processor state reset.")
    override fun onFlush() {
        limiter?.reset()
    }

    override fun onReset() {
        limiter?.reset()
        limiter = null
    }
}
