package com.personal.aivideostudio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer

/**
 * Export-time room ambience, echo and stereo-width processing.
 * The source track remains untouched; all state is local to one export stream.
 */
@androidx.media3.common.util.UnstableApi
class AudioSpatialProcessor(
    private val echoPercent: Int,
    private val reverbPercent: Int,
    private val stereoWidthPercent: Int
) : BaseAudioProcessor() {
    private var channels = 0
    private var sampleRate = 0
    private var delayLines = emptyArray<FloatArray>()
    private var writeFrame = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.sampleRate <= 0 ||
            inputAudioFormat.channelCount !in 1..2
        ) return AudioProcessor.AudioFormat.NOT_SET
        channels = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate
        val length = (sampleRate * 0.24f).toInt().coerceAtLeast(1)
        delayLines = Array(channels) { FloatArray(length) }
        writeFrame = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining() || channels == 0) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val echo = echoPercent.coerceIn(0, 100) / 100f
        val reverb = reverbPercent.coerceIn(0, 100) / 100f
        val width = stereoWidthPercent.coerceIn(0, 200) / 100f
        val delayLength = delayLines.firstOrNull()?.size ?: 1
        val echoDelay = (sampleRate * 0.14f).toInt().coerceIn(1, delayLength - 1)
        val tapA = (sampleRate * 0.031f).toInt().coerceIn(1, delayLength - 1)
        val tapB = (sampleRate * 0.047f).toInt().coerceIn(1, delayLength - 1)
        val tapC = (sampleRate * 0.071f).toInt().coerceIn(1, delayLength - 1)

        while (inputBuffer.remaining() >= channels * 2) {
            val dry = FloatArray(channels) { inputBuffer.short.toFloat() / 32768f }
            val wet = FloatArray(channels)
            for (c in 0 until channels) {
                val line = delayLines[c]
                fun read(delay: Int): Float = line[(writeFrame - delay + delayLength) % delayLength]
                val echoSample = read(echoDelay)
                val room = read(tapA) * 0.38f + read(tapB) * 0.27f + read(tapC) * 0.18f
                wet[c] = dry[c] + echoSample * (echo * 0.48f) + room * (reverb * 0.52f)
                line[writeFrame] = (dry[c] + echoSample * 0.24f + room * (reverb * 0.12f)).coerceIn(-1.5f, 1.5f)
            }
            if (channels == 2 && stereoWidthPercent != 100) {
                val mid = (wet[0] + wet[1]) * 0.5f
                val side = (wet[0] - wet[1]) * 0.5f * width
                wet[0] = mid + side
                wet[1] = mid - side
            }
            for (c in 0 until channels) {
                output.putShort((wet[c].coerceIn(-0.999f, 0.999f) * 32767f).toInt().toShort())
            }
            writeFrame = (writeFrame + 1) % delayLength
        }
        output.flip()
    }

    override fun onFlush() {
        delayLines.forEach { it.fill(0f) }
        writeFrame = 0
    }

    override fun onReset() {
        channels = 0
        sampleRate = 0
        delayLines = emptyArray()
        writeFrame = 0
    }
}
