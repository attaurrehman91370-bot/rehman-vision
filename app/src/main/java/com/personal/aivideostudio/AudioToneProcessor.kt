package com.personal.aivideostudio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

@UnstableApi
/**
 * Lightweight real-time 3-band tone shaping and soft-knee dynamics for Media3 PCM export.
 * Operates on decoded PCM only; it never changes sample rate, duration, or playback speed.
 */
class AudioToneProcessor(
    private val bassDb: Float,
    private val midDb: Float,
    private val trebleDb: Float,
    private val enhancerAmount: Float
) : BaseAudioProcessor() {
    private data class Coeff(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)
    private class Filter(private val c: Coeff) {
        private var x1 = 0.0; private var x2 = 0.0
        private var y1 = 0.0; private var y2 = 0.0
        fun process(input: Double): Double {
            val output = (c.b0 * input + c.b1 * x1 + c.b2 * x2 - c.a1 * y1 - c.a2 * y2)
            x2 = x1; x1 = input; y2 = y1; y1 = output
            return output
        }
        fun reset() { x1=0.0; x2=0.0; y1=0.0; y2=0.0 }
    }
    private var filters = emptyList<Filter>()
    private var channelCount = 0
    private var envelope = 0.0
    private var release = 0.0
    private var attack = 0.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount <= 0) return AudioProcessor.AudioFormat.NOT_SET
        channelCount = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate.toDouble()
        filters = (0 until channelCount).flatMap {
            listOf(
                Filter(peak(rate, 120.0, bassDb.toDouble(), 0.85)),
                Filter(peak(rate, 1100.0, midDb.toDouble(), 0.9)),
                Filter(peak(rate, 6500.0, trebleDb.toDouble(), 0.8))
            )
        }
        attack = kotlin.math.exp(-1.0 / (rate * 0.010))
        release = kotlin.math.exp(-1.0 / (rate * 0.180))
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining() || channelCount <= 0) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        var sampleIndex = 0
        val amount = enhancerAmount.coerceIn(0f, 1f).toDouble()
        while (inputBuffer.remaining() >= 2) {
            val channel = sampleIndex % channelCount
            val raw = inputBuffer.short.toDouble() / 32768.0
            val chain = channel * 3
            var value = filters[chain].process(raw)
            value = filters[chain + 1].process(value)
            value = filters[chain + 2].process(value)
            val absValue = kotlin.math.abs(value)
            val coefficient = if (absValue > envelope) attack else release
            envelope = coefficient * envelope + (1.0 - coefficient) * absValue
            if (amount > 0.0) {
                val threshold = 0.72
                val ratio = 1.0 + amount * 2.0
                if (envelope > threshold) {
                    val desired = threshold + (envelope - threshold) / ratio
                    val gain = desired / envelope.coerceAtLeast(0.00001)
                    value *= gain
                }
                // Soft saturation is a final safety stage, not hard clipping.
                val drive = 1.0 + amount * 0.22
                value = kotlin.math.tanh(value * drive) / kotlin.math.tanh(drive)
            }
            output.putShort((value.coerceIn(-0.999f.toDouble(), 0.999f.toDouble()) * 32767.0).toInt().toShort())
            sampleIndex++
        }
        output.flip()
    }

    @Deprecated("Deprecated Media3 lifecycle callback; required for processor state reset.")
    override fun onFlush() { filters.forEach { it.reset() }; envelope = 0.0 }
    override fun onReset() { filters = emptyList(); channelCount = 0; envelope = 0.0 }

    private fun peak(sampleRate: Double, frequency: Double, gainDb: Double, q: Double): Coeff {
        val a = 10.0.pow(gainDb / 40.0)
        val w = 2.0 * PI * frequency.coerceAtMost(sampleRate * 0.45) / sampleRate
        val alpha = sin(w) / (2.0 * q)
        val cosW = cos(w)
        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cosW
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cosW
        val a2 = 1.0 - alpha / a
        return Coeff(b0/a0, b1/a0, b2/a0, a1/a0, a2/a0)
    }
}
