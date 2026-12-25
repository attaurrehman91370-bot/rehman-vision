package com.personal.aivideostudio

import androidx.media3.common.C
import androidx.media3.common.audio.SpeedProvider
import kotlin.math.roundToLong

/**
 * Shared source-time speed-curve math for preview/export timeline planning.
 *
 * Curves use the same one-second phase buckets as EditorActivity's Media3
 * SpeedProvider. Source time is absolute within the imported clip, so splitting
 * a clip does not restart the curve or shift the embedded audio phase.
 */
@androidx.media3.common.util.UnstableApi
internal object TransitionSpeedTimeline {
    private const val PHASE_DURATION_MS = 1_000L

    fun factorAt(sourceTimeMs: Long, curve: String): Float {
        if (sourceTimeMs < 0L) return 1f
        val phase = ((sourceTimeMs / PHASE_DURATION_MS) % 4L).toInt()
        return when (curve) {
            "Montage" -> if (phase % 2 == 0) 1.8f else 0.65f
            "Hero" -> when (phase) {
                0 -> 0.45f
                1, 2 -> 1f
                else -> 0.55f
            }
            "Jump Cut" -> if (phase % 2 == 0) 2.2f else 0.8f
            else -> 1f
        }
    }

    fun speedProvider(sourceStartMs: Long, baseSpeed: Float, curve: String): SpeedProvider {
        require(sourceStartMs >= 0L) { "Source start cannot be negative." }
        require(baseSpeed.isFinite() && baseSpeed > 0f) { "Base speed must be finite and positive." }
        return object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float =
                speedAt(sourceStartMs, timeUs, baseSpeed, curve)

            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long =
                if (curve == "None" || curve.isBlank()) C.TIME_UNSET
                else nextSpeedChangeTimeUs(sourceStartMs, timeUs)
        }
    }

    fun speedAt(sourceStartMs: Long, relativeTimeUs: Long, baseSpeed: Float, curve: String): Float {
        require(sourceStartMs >= 0L) { "Source start cannot be negative." }
        require(relativeTimeUs >= 0L) { "Relative source time cannot be negative." }
        require(baseSpeed.isFinite() && baseSpeed > 0f) { "Base speed must be finite and positive." }
        val relativeMs = relativeTimeUs / 1_000L
        val absoluteMs = checkedAdd(sourceStartMs, relativeMs)
        return (baseSpeed.coerceIn(0.2f, 8f) * factorAt(absoluteMs, curve)).coerceIn(0.2f, 8f)
    }

    fun nextSpeedChangeTimeUs(sourceStartMs: Long, relativeTimeUs: Long): Long {
        require(sourceStartMs >= 0L && relativeTimeUs >= 0L) {
            "Source time values cannot be negative."
        }
        val absoluteUs = checkedAddUs(sourceStartMs, relativeTimeUs)
        val phase = absoluteUs / 1_000_000L
        require(phase < Long.MAX_VALUE / 1_000_000L) { "Next speed change exceeds the supported range." }
        val nextBoundaryUs = (phase + 1L) * 1_000_000L
        require(relativeTimeUs < Long.MAX_VALUE) { "Relative source time exceeds the supported range." }
        return (nextBoundaryUs - sourceStartMs * 1_000L).coerceAtLeast(relativeTimeUs + 1L)
    }

    fun outputDurationMs(sourceStartMs: Long, sourceEndMs: Long, baseSpeed: Float, curve: String): Long {
        validateRange(sourceStartMs, sourceEndMs, baseSpeed)
        if (curve == "None" || curve.isBlank()) {
            return ((sourceEndMs - sourceStartMs) / baseSpeed.coerceIn(0.2f, 8f)).toLong().coerceAtLeast(1L)
        }
        val boundedSpeed = baseSpeed.coerceIn(0.2f, 8f)
        val cycleDurationMs = PHASE_DURATION_MS * 4L
        val prefixRemainder = sourceStartMs % cycleDurationMs
        val prefixLength = if (prefixRemainder == 0L) 0L else cycleDurationMs - prefixRemainder
        val prefixEnd = sourceStartMs + minOf(prefixLength, sourceEndMs - sourceStartMs)

        var outputMs = integrateSpeedCurveRange(sourceStartMs, prefixEnd, boundedSpeed, curve)
        val completeCycles = (sourceEndMs - prefixEnd) / cycleDurationMs
        if (completeCycles > 0L) {
            var oneCycleMs = 0.0
            for (phase in 0L until 4L) {
                val speed = (boundedSpeed * factorAt(phase * PHASE_DURATION_MS, curve)).coerceIn(0.2f, 8f)
                oneCycleMs += PHASE_DURATION_MS.toDouble() / speed.toDouble()
            }
            outputMs += completeCycles.toDouble() * oneCycleMs
        }
        val fullCycleEnd = prefixEnd + completeCycles * cycleDurationMs
        outputMs += integrateSpeedCurveRange(fullCycleEnd, sourceEndMs, boundedSpeed, curve)
        return outputMs.roundToLong().coerceAtLeast(1L)
    }

    /**
     * Integrates a range shorter than one four-second curve cycle. This keeps
     * long-clip duration calculations bounded to at most four phase segments.
     */
    private fun integrateSpeedCurveRange(
        sourceStartMs: Long,
        sourceEndMs: Long,
        baseSpeed: Float,
        curve: String
    ): Double {
        var cursor = sourceStartMs
        var outputMs = 0.0
        while (cursor < sourceEndMs) {
            val remainder = cursor % PHASE_DURATION_MS
            val step = PHASE_DURATION_MS - remainder
            val end = minOf(sourceEndMs, cursor + minOf(step, sourceEndMs - cursor))
            val speed = (baseSpeed * factorAt(cursor, curve)).coerceIn(0.2f, 8f)
            outputMs += (end - cursor).toDouble() / speed.toDouble()
            cursor = end
        }
        return outputMs
    }

    /** Maps an absolute source split point to output-time offset from the clip's trimmed start. */
    fun outputOffsetMs(
        sourceStartMs: Long,
        splitSourceTimeMs: Long,
        baseSpeed: Float,
        curve: String
    ): Long {
        require(sourceStartMs >= 0L && splitSourceTimeMs >= sourceStartMs) {
            "Split source time must not precede the trimmed clip start."
        }
        return if (splitSourceTimeMs == sourceStartMs) 0L
        else outputDurationMs(sourceStartMs, splitSourceTimeMs, baseSpeed, curve)
    }

    fun sourceSpanForTrailingOutputDurationMs(
        lowerSourceBoundMs: Long,
        boundarySourceMs: Long,
        baseSpeed: Float,
        curve: String,
        requestedOutputDurationMs: Long
    ): Long {
        require(lowerSourceBoundMs >= 0L && boundarySourceMs > lowerSourceBoundMs) {
            "Source boundary range must be positive and non-negative."
        }
        require(requestedOutputDurationMs > 0L) { "Output duration must be positive." }
        val available = outputDurationMs(lowerSourceBoundMs, boundarySourceMs, baseSpeed, curve)
        if (available <= requestedOutputDurationMs) return boundarySourceMs - lowerSourceBoundMs
        if (curve == "None" || curve.isBlank()) {
            val speed = baseSpeed.coerceIn(0.2f, 8f).toDouble()
            val exactSpan = (requestedOutputDurationMs.toDouble() * speed).roundToLong()
            return exactSpan.coerceIn(1L, boundarySourceMs - lowerSourceBoundMs)
        }
        var low = lowerSourceBoundMs
        var high = boundarySourceMs
        while (low < high) {
            val middle = low + (high - low) / 2L
            val candidateDuration = outputDurationMs(middle, boundarySourceMs, baseSpeed, curve)
            if (candidateDuration > requestedOutputDurationMs) low = middle + 1L else high = middle
        }
        val candidates = listOf(low, (low - 1L).coerceAtLeast(lowerSourceBoundMs))
        val bestStart = candidates.minBy { candidate ->
            kotlin.math.abs(outputDurationMs(candidate, boundarySourceMs, baseSpeed, curve) - requestedOutputDurationMs)
        }
        return boundarySourceMs - bestStart
    }

    fun sourceOffsetMsForOutputMs(
        sourceStartMs: Long,
        sourceEndMs: Long,
        baseSpeed: Float,
        curve: String,
        outputOffsetMs: Long
    ): Long {
        validateRange(sourceStartMs, sourceEndMs, baseSpeed)
        require(outputOffsetMs >= 0L) { "Output offset cannot be negative." }
        if (outputOffsetMs == 0L) return 0L
        if (curve == "None" || curve.isBlank()) {
            return (outputOffsetMs.toDouble() * baseSpeed.coerceIn(0.2f, 8f))
                .toLong().coerceIn(0L, sourceEndMs - sourceStartMs)
        }
        val totalOutput = outputDurationMs(sourceStartMs, sourceEndMs, baseSpeed, curve)
        if (outputOffsetMs >= totalOutput) return sourceEndMs - sourceStartMs

        var remainingOutput = outputOffsetMs.toDouble()
        val cycleDurationMs = PHASE_DURATION_MS * 4L
        val prefixRemainder = sourceStartMs % cycleDurationMs
        val prefixLength = if (prefixRemainder == 0L) 0L else cycleDurationMs - prefixRemainder
        val prefixEnd = sourceStartMs + minOf(prefixLength, sourceEndMs - sourceStartMs)
        val prefixOutput = integrateSpeedCurveRange(sourceStartMs, prefixEnd, baseSpeed.coerceIn(0.2f, 8f), curve)
        if (remainingOutput <= prefixOutput) {
            return sourceOffsetWithinRange(sourceStartMs, prefixEnd, baseSpeed, curve, remainingOutput)
        }
        remainingOutput -= prefixOutput

        var cursor = prefixEnd
        val completeCycles = (sourceEndMs - cursor) / cycleDurationMs
        if (completeCycles > 0L) {
            val oneCycleOutput = integrateSpeedCurveRange(0L, cycleDurationMs, baseSpeed.coerceIn(0.2f, 8f), curve)
            val cyclesToSkip = (remainingOutput / oneCycleOutput).toLong().coerceAtMost(completeCycles)
            if (cyclesToSkip > 0L) {
                cursor += cyclesToSkip * cycleDurationMs
                remainingOutput -= cyclesToSkip.toDouble() * oneCycleOutput
            }
        }
        if (cursor >= sourceEndMs) return sourceEndMs - sourceStartMs
        return (cursor - sourceStartMs) + sourceOffsetWithinRange(cursor, sourceEndMs, baseSpeed, curve, remainingOutput)
    }

    /** Inverts a sub-cycle range by visiting at most four one-second phases. */
    private fun sourceOffsetWithinRange(
        sourceStartMs: Long,
        sourceEndMs: Long,
        baseSpeed: Float,
        curve: String,
        requestedOutputMs: Double
    ): Long {
        var cursor = sourceStartMs
        var remainingOutput = requestedOutputMs
        val boundedSpeed = baseSpeed.coerceIn(0.2f, 8f)
        while (cursor < sourceEndMs) {
            val step = PHASE_DURATION_MS - cursor % PHASE_DURATION_MS
            val end = minOf(sourceEndMs, cursor + minOf(step, sourceEndMs - cursor))
            val speed = (boundedSpeed * factorAt(cursor, curve)).coerceIn(0.2f, 8f)
            val outputSpan = (end - cursor).toDouble() / speed.toDouble()
            if (remainingOutput <= outputSpan) {
                val sourceDelta = (remainingOutput * speed.toDouble()).roundToLong()
                return (cursor - sourceStartMs + sourceDelta).coerceIn(0L, sourceEndMs - sourceStartMs)
            }
            remainingOutput -= outputSpan
            cursor = end
        }
        return sourceEndMs - sourceStartMs
    }

    private fun validateRange(sourceStartMs: Long, sourceEndMs: Long, baseSpeed: Float) {
        require(sourceStartMs >= 0L && sourceEndMs > sourceStartMs) {
            "Source range must be positive and non-negative."
        }
        require(baseSpeed.isFinite() && baseSpeed > 0f) {
            "Base speed must be finite and positive."
        }
    }

    private fun checkedAdd(left: Long, right: Long): Long {
        require(left >= 0L && right >= 0L && left <= Long.MAX_VALUE - right) {
            "Source timeline exceeds the supported range."
        }
        return left + right
    }

    private fun checkedAddUs(sourceStartMs: Long, relativeTimeUs: Long): Long {
        require(sourceStartMs <= Long.MAX_VALUE / 1_000L) { "Source time exceeds the supported range." }
        val startUs = sourceStartMs * 1_000L
        require(startUs <= Long.MAX_VALUE - relativeTimeUs) { "Source time exceeds the supported range." }
        return startUs + relativeTimeUs
    }
}
