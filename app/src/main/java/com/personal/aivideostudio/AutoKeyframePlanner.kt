package com.personal.aivideostudio

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, bounded planner for Auto Keyframe. Samples are normalized to the source frame.
 * It deliberately emits only properties supported by measurable content movement.
 */
internal object AutoKeyframePlanner {
    enum class Property { POSITION, SCALE, ROTATION, OPACITY }

    data class Sample(
        val timeMs: Long,
        val centerX: Float = 0.5f,
        val centerY: Float = 0.5f,
        val subjectWidth: Float = 0f,
        val subjectHeight: Float = 0f,
        val luminance: Float = 0.5f
    )

    data class BaseTransform(
        val zoom: Int = 100,
        val x: Int = 0,
        val y: Int = 0,
        val rotation: Int = 0,
        val opacity: Int = 100
    )

    data class Transform(
        val timeMs: Long,
        val zoom: Int,
        val x: Int,
        val y: Int,
        val rotation: Int,
        val opacity: Int
    )

    data class Plan(val properties: Set<Property>, val frames: List<Transform>)

    fun create(
        durationMs: Long,
        samples: List<Sample>,
        base: BaseTransform = BaseTransform(),
        maxFrames: Int = MAX_KEYFRAMES
    ): Plan {
        val duration = durationMs.coerceAtLeast(1L)
        val candidates = samples.asSequence()
            .filter { it.timeMs in 0L..duration }
            .sortedBy { it.timeMs }
            .distinctBy { it.timeMs }
            .toList()
        if (candidates.isEmpty()) return Plan(emptySet(), emptyList())
        val ordered = if (candidates.size > MAX_SAMPLES) evenlySample(candidates, MAX_SAMPLES) else candidates
        val timelineSamples = if (ordered.size == 1 && duration > 1L) {
            listOf(ordered.first().copy(timeMs = 0L), ordered.first().copy(timeMs = duration))
        } else ordered

        val first = timelineSamples.first()
        val centerTravel = timelineSamples.maxOf { hypot((it.centerX - first.centerX).toDouble(), (it.centerY - first.centerY).toDouble()) }.toFloat()
        val sizeValues = timelineSamples.map { max(it.subjectWidth * it.subjectHeight, 0f) }.filter { it > 0f }
        val sizeVariation = if (sizeValues.size >= 2) {
            val low = sizeValues.minOrNull()!!.coerceAtLeast(0.0001f)
            (sizeValues.maxOrNull()!! - low) / low
        } else 0f

        val properties = linkedSetOf<Property>()
        if (centerTravel >= POSITION_THRESHOLD) properties.add(Property.POSITION)
        if (sizeVariation >= SCALE_THRESHOLD || timelineSamples.size == 1 || sizeValues.isEmpty()) properties.add(Property.SCALE)
        if (hasMeaningfulPathTurn(timelineSamples)) properties.add(Property.ROTATION)
        val fade = detectFade(timelineSamples)
        if (fade != Fade.NONE) properties.add(Property.OPACITY)
        if (properties.isEmpty()) properties.add(Property.SCALE)

        val limit = maxFrames.coerceIn(2, MAX_KEYFRAMES)
        val selected = evenlySample(timelineSamples, limit)
        val frames = selected.mapIndexed { index, sample ->
            val progress = if (selected.size <= 1) 0f else index.toFloat() / (selected.size - 1)
            val relativeX = (0.5f - sample.centerX).coerceIn(-0.35f, 0.35f)
            val relativeY = (0.5f - sample.centerY).coerceIn(-0.35f, 0.35f)
            val area = (sample.subjectWidth * sample.subjectHeight).coerceAtLeast(0.0001f)
            val referenceArea = (first.subjectWidth * first.subjectHeight).coerceAtLeast(0.0001f)
            val subjectScale = if (sample.subjectWidth > 0f && sample.subjectHeight > 0f) {
                (kotlin.math.sqrt(referenceArea / area)).coerceIn(0.85f, 1.2f)
            } else 1f + 0.08f * progress
            val gentleImageZoom = 1f + 0.08f * progress
            val rotationOffset = if (Property.ROTATION in properties) pathRotation(timelineSamples, sample.timeMs) else 0f
            val opacityFactor = when (fade) {
                Fade.IN -> progress
                Fade.OUT -> 1f - progress
                Fade.NONE -> 1f
            }
            Transform(
                timeMs = sample.timeMs.coerceIn(0L, duration),
                zoom = if (Property.SCALE in properties) (base.zoom * (if (ordered.size == 1 || sizeValues.isEmpty() || sizeVariation < SCALE_THRESHOLD) gentleImageZoom else subjectScale)).toInt().coerceIn(10, 500) else base.zoom,
                x = if (Property.POSITION in properties) (base.x + relativeX * 40f).toInt().coerceIn(-100, 100) else base.x,
                y = if (Property.POSITION in properties) (base.y + relativeY * 40f).toInt().coerceIn(-100, 100) else base.y,
                rotation = if (Property.ROTATION in properties) (base.rotation + rotationOffset).toInt().coerceIn(-180, 180) else base.rotation,
                opacity = if (Property.OPACITY in properties) (base.opacity * opacityFactor).toInt().coerceIn(0, 100) else base.opacity
            )
        }.distinctBy { it.timeMs }
        return Plan(properties, frames)
    }

    private enum class Fade { NONE, IN, OUT }

    private fun detectFade(samples: List<Sample>): Fade {
        if (samples.size < 3) return Fade.NONE
        val values = samples.map { it.luminance.coerceIn(0f, 1f) }
        val rising = values.zipWithNext().count { (a, b) -> b >= a - 0.035f }
        val falling = values.zipWithNext().count { (a, b) -> b <= a + 0.035f }
        val pairs = values.size - 1
        return when {
            values.first() <= 0.12f && values.last() - values.first() >= 0.22f && rising >= pairs * 0.75f -> Fade.IN
            values.last() <= 0.12f && values.first() - values.last() >= 0.22f && falling >= pairs * 0.75f -> Fade.OUT
            else -> Fade.NONE
        }
    }

    private fun hasMeaningfulPathTurn(samples: List<Sample>): Boolean {
        if (samples.size < 3) return false
        val angles = samples.zipWithNext().mapNotNull { (a, b) ->
            val dx = b.centerX - a.centerX
            val dy = b.centerY - a.centerY
            if (hypot(dx.toDouble(), dy.toDouble()) < 0.015) null else atan2(dy, dx)
        }
        if (angles.size < 2) return false
        val normalized = angles.zipWithNext().map { (a, b) ->
            var delta = b - a
            while (delta > Math.PI.toFloat()) delta -= (Math.PI * 2).toFloat()
            while (delta < -Math.PI.toFloat()) delta += (Math.PI * 2).toFloat()
            abs(delta)
        }
        return normalized.any { it >= ROTATION_THRESHOLD_RAD }
    }

    private fun pathRotation(samples: List<Sample>, timeMs: Long): Float {
        val index = samples.indexOfFirst { it.timeMs == timeMs }.coerceAtLeast(0)
        val before = samples.getOrNull((index - 1).coerceAtLeast(0)) ?: return 0f
        val after = samples.getOrNull((index + 1).coerceAtMost(samples.lastIndex)) ?: return 0f
        val angle = Math.toDegrees(atan2((after.centerY - before.centerY).toDouble(), (after.centerX - before.centerX).toDouble()))
        return (angle * 0.08).toFloat().coerceIn(-6f, 6f)
    }

    private fun evenlySample(samples: List<Sample>, limit: Int): List<Sample> {
        if (samples.size <= limit) return samples
        return (0 until limit).map { index ->
            samples[(index.toLong() * (samples.lastIndex) / (limit - 1)).toInt()]
        }.distinctBy { it.timeMs }
    }

    private const val MAX_SAMPLES = 24
    private const val MAX_KEYFRAMES = 24
    private const val POSITION_THRESHOLD = 0.045f
    private const val SCALE_THRESHOLD = 0.12f
    private const val ROTATION_THRESHOLD_RAD = 0.22
}
