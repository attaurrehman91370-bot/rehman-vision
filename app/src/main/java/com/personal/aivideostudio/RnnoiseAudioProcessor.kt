package com.personal.aivideostudio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import cn.enaium.rnnoise.Rnnoise
import cn.enaium.rnnoise.createRnnoise
import java.nio.ByteBuffer

/**
 * Offline RNNoise speech denoising stage for Media3 export.
 * Receives 48 kHz PCM16 from the preceding Sonic resampler.
 * Uses an independent recurrent state for each channel.
 */
@androidx.media3.common.util.UnstableApi
class RnnoiseAudioProcessor : BaseAudioProcessor() {
    private var channels = 0
    private var denoisers: List<Rnnoise> = emptyList()
    private var inputFrames = emptyArray<FloatArray>()
    private var outputFrames = emptyArray<FloatArray>()
    private var pendingSamples = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.sampleRate != 48_000 ||
            inputAudioFormat.channelCount !in 1..2
        ) return AudioProcessor.AudioFormat.NOT_SET

        closeDenoisers()
        channels = inputAudioFormat.channelCount
        denoisers = List(channels) { createRnnoise() }
        inputFrames = Array(channels) { FloatArray(480) }
        outputFrames = Array(channels) { FloatArray(480) }
        pendingSamples = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining() || channels == 0) return
        val output = replaceOutputBuffer(inputBuffer.remaining() + pendingSamples * 2)
        while (inputBuffer.remaining() >= 2) {
            val channel = pendingSamples % channels
            inputFrames[channel][pendingSamples / channels] =
                inputBuffer.short.toFloat() / 32768f
            if (channel == channels - 1) {
                val frameIndex = pendingSamples / channels
                if (frameIndex == 479) {
                    for (c in 0 until channels) {
                        denoisers[c].processFrame(inputFrames[c], outputFrames[c])
                    }
                    for (i in 0 until 480) {
                        for (c in 0 until channels) {
                            val sample = (outputFrames[c][i].coerceIn(-1f, 1f) * 32767f).toInt()
                            output.putShort(sample.toShort())
                        }
                    }
                    pendingSamples = 0
                    continue
                }
            }
            pendingSamples++
        }
        output.flip()
    }

    override fun onFlush() {
        pendingSamples = 0
        // RNNoise carries temporal state. Recreate it at each new stream flush.
        val old = denoisers
        denoisers = emptyList()
        old.forEach { runCatching { it.close() } }
        if (channels in 1..2) denoisers = List(channels) { createRnnoise() }
    }

    override fun onReset() {
        closeDenoisers()
        channels = 0
        inputFrames = emptyArray()
        outputFrames = emptyArray()
        pendingSamples = 0
    }

    private fun closeDenoisers() {
        denoisers.forEach { runCatching { it.close() } }
        denoisers = emptyList()
    }
}
