package com.personal.aivideostudio

import java.nio.ByteBuffer

/**
 * Groups interleaved PCM16 into the fixed 480-frame blocks RNNoise requires.
 *
 * The denoiser itself is injected so the buffering rules, in particular the
 * end-of-stream flush of an incomplete final block, can be unit tested on the JVM.
 */
class RnnoiseFrameChunker(
    private val channels: Int,
    private val processChannel: (channel: Int, input: FloatArray, output: FloatArray) -> Unit
) {
    private val inputFrames = Array(channels) { FloatArray(FRAME_SIZE) }
    private val outputFrames = Array(channels) { FloatArray(FRAME_SIZE) }
    private var pendingSamples = 0

    init {
        require(channels in 1..2) { "RNNoise chunker supports mono and stereo only." }
    }

    /** Upper bound of output bytes produced by [queue] for [inputBytes] of new input. */
    fun maxOutputBytes(inputBytes: Int): Int = inputBytes + pendingSamples * 2

    /** Bytes [flush] will write for the currently buffered partial block. */
    fun flushOutputBytes(): Int = (pendingSamples / channels) * channels * 2

    fun queue(input: ByteBuffer, output: ByteBuffer) {
        while (input.remaining() >= 2) {
            val channel = pendingSamples % channels
            val frame = pendingSamples / channels
            inputFrames[channel][frame] = input.short.toFloat() / 32768f
            pendingSamples++
            if (channel == channels - 1 && frame == FRAME_SIZE - 1) {
                processBlock()
                writeFrames(output, FRAME_SIZE)
                pendingSamples = 0
            }
        }
    }

    /**
     * Emits the remaining partial block. The block is zero padded for RNNoise, but only the
     * samples that were really received are written, so output length equals input length.
     */
    fun flush(output: ByteBuffer) {
        val completeFrames = pendingSamples / channels
        if (pendingSamples == 0) return
        for (c in 0 until channels) {
            java.util.Arrays.fill(inputFrames[c], completeFrames, FRAME_SIZE, 0f)
        }
        if (completeFrames > 0) {
            processBlock()
            writeFrames(output, completeFrames)
        }
        pendingSamples = 0
    }

    fun reset() {
        pendingSamples = 0
    }

    private fun processBlock() {
        for (c in 0 until channels) processChannel(c, inputFrames[c], outputFrames[c])
    }

    private fun writeFrames(output: ByteBuffer, frames: Int) {
        for (i in 0 until frames) {
            for (c in 0 until channels) {
                val sample = (outputFrames[c][i].coerceIn(-1f, 1f) * 32767f).toInt()
                output.putShort(sample.toShort())
            }
        }
    }

    companion object {
        const val FRAME_SIZE = 480
    }
}
