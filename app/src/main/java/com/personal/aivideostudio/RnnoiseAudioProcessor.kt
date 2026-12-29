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
    private var chunker: RnnoiseFrameChunker? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.sampleRate != 48_000 ||
            inputAudioFormat.channelCount !in 1..2
        ) return AudioProcessor.AudioFormat.NOT_SET

        closeDenoisers()
        channels = inputAudioFormat.channelCount
        denoisers = List(channels) { createRnnoise() }
        chunker = newChunker()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val activeChunker = chunker ?: return
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(activeChunker.maxOutputBytes(inputBuffer.remaining()))
        activeChunker.queue(inputBuffer, output)
        output.flip()
    }

    override fun onQueueEndOfStream() {
        val activeChunker = chunker ?: return
        val bytes = activeChunker.flushOutputBytes()
        if (bytes <= 0) return
        val output = replaceOutputBuffer(bytes)
        activeChunker.flush(output)
        output.flip()
    }

    @Deprecated("Deprecated Media3 lifecycle callback; required for processor state reset.")
    override fun onFlush() {
        chunker?.reset()
        // RNNoise carries temporal state. Recreate it at each new stream flush.
        val old = denoisers
        denoisers = emptyList()
        old.forEach { runCatching { it.close() } }
        if (channels in 1..2) {
            denoisers = List(channels) { createRnnoise() }
            chunker = newChunker()
        }
    }

    override fun onReset() {
        closeDenoisers()
        channels = 0
        chunker = null
    }

    private fun newChunker() = RnnoiseFrameChunker(channels) { channel, input, output ->
        denoisers[channel].processFrame(input, output)
    }

    private fun closeDenoisers() {
        denoisers.forEach { runCatching { it.close() } }
        denoisers = emptyList()
    }
}
