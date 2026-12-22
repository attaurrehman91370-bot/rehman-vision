package com.personal.aivideostudio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object AutoMotionProfile {
    data class Transform(val scale: Float, val x: Float, val y: Float, val rotation: Float)

    val styles = listOf(
        "Cinematic Push", "Cinematic Pull", "Pan Left", "Pan Right",
        "Tilt Up", "Tilt Down", "Orbit Left", "Orbit Right",
        "Ken Burns", "Dynamic Zoom", "Documentary Drift", "Subtle Handheld", "Static"
    )

    fun evaluate(style: String, progress: Float, intensity: Float): Transform {
        val t = progress.coerceIn(0f, 1f)
        val strength = intensity.coerceIn(0f, 1f)
        val smooth = (1f - cos(t * PI.toFloat())) / 2f
        val wave = sin(t * 2f * PI.toFloat())
        val zoom = 1f + 0.10f * strength
        return when (style) {
            "Cinematic Push" -> Transform(1f + (zoom - 1f) * smooth, 0f, 0f, 0f)
            "Cinematic Pull" -> Transform(zoom - (zoom - 1f) * smooth, 0f, 0f, 0f)
            "Pan Left" -> Transform(1.06f * strength + 1f - strength, (0.08f * strength) * (1f - 2f * smooth), 0f, 0f)
            "Pan Right" -> Transform(1.06f * strength + 1f - strength, (-0.08f * strength) * (1f - 2f * smooth), 0f, 0f)
            "Tilt Up" -> Transform(1f + 0.05f * strength, 0f, 0.07f * strength * (1f - 2f * smooth), 0f)
            "Tilt Down" -> Transform(1f + 0.05f * strength, 0f, -0.07f * strength * (1f - 2f * smooth), 0f)
            "Orbit Left" -> Transform(1f + 0.07f * strength * smooth, 0.045f * strength * (1f - 2f * smooth), 0f, -1.4f * strength * smooth)
            "Orbit Right" -> Transform(1f + 0.07f * strength * smooth, -0.045f * strength * (1f - 2f * smooth), 0f, 1.4f * strength * smooth)
            "Ken Burns" -> Transform(1f + 0.08f * strength * smooth, -0.035f * strength * (1f - 2f * smooth), 0.025f * strength * (1f - 2f * smooth), 0f)
            "Dynamic Zoom" -> Transform(1f + 0.16f * strength * smooth, 0f, 0f, 0f)
            "Documentary Drift" -> Transform(1f + 0.035f * strength * smooth, 0.025f * strength * (1f - 2f * smooth), 0.015f * strength * (1f - 2f * smooth), 0f)
            "Subtle Handheld" -> Transform(1f + 0.025f * strength, 0.006f * strength * wave, 0.006f * strength * cos(t * 2f * PI.toFloat()), 0.35f * strength * wave)
            else -> Transform(1f, 0f, 0f, 0f)
        }
    }
}
