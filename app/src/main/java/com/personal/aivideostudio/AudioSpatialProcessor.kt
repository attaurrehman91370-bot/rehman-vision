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
            val leftDry = inputBuffer.short.toFloat() / 32768f
            val rightDry = if (channels == 2) inputBuffer.short.toFloat() / 32768f else leftDry
            val leftLine = delayLines[0]
            val leftEcho = leftLine[(writeFrame - echoDelay + delayLength) % delayLength]
            val leftRoom = leftLine[(writeFrame - tapA + delayLength) % delayLength] * 0.38f +
                leftLine[(writeFrame - tapB + delayLength) % delayLength] * 0.27f +
                leftLine[(writeFrame - tapC + delayLength) % delayLength] * 0.18f
            var leftWet = leftDry + leftEcho * (echo * 0.48f) + leftRoom * (reverb * 0.52f)
            leftLine[writeFrame] = (leftDry + leftEcho * 0.24f + leftRoom * (reverb * 0.12f)).coerceIn(-1.5f, 1.5f)

            var rightWet = leftWet
            if (channels == 2) {
                val rightLine = delayLines[1]
                val rightEcho = rightLine[(writeFrame - echoDelay + delayLength) % delayLength]
                val rightRoom = rightLine[(writeFrame - tapA + delayLength) % delayLength] * 0.38f +
                    rightLine[(writeFrame - tapB + delayLength) % delayLength] * 0.27f +
                    rightLine[(writeFrame - tapC + delayLength) % delayLength] * 0.18f
                rightWet = rightDry + rightEcho * (echo * 0.48f) + rightRoom * (reverb * 0.52f)
                rightLine[writeFrame] = (rightDry + rightEcho * 0.24f + rightRoom * (reverb * 0.12f)).coerceIn(-1.5f, 1.5f)
                if (stereoWidthPercent != 100) {
                    val mid = (leftWet + rightWet) * 0.5f
                    val side = (leftWet - rightWet) * 0.5f * width
                    leftWet = mid + side
                    rightWet = mid - side
                }
            }
            output.putShort((leftWet.coerceIn(-0.999f, 0.999f) * 32767f).toInt().toShort())
            if (channels == 2) output.putShort((rightWet.coerceIn(-0.999f, 0.999f) * 32767f).toInt().toShort())
            writeFrame = (writeFrame + 1) % delayLength
        }
        output.flip()
    }

    @Deprecated("Deprecated Media3 lifecycle callback; required for processor state reset.")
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
