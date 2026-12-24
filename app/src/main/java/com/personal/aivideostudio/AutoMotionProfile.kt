package com.personal.aivideostudio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object AutoMotionProfile {
    data class Transform(val scale: Float, val x: Float, val y: Float, val rotation: Float)
    data class Category(val id: String, val title: String)
    data class MotionEffect(
        val id: String,
        val name: String,
        val categoryId: String,
        val categoryTitle: String,
        val targetLabel: String,
        val family: Int,
        val variation: Int
    )

    val categories = listOf(
        Category("documentary", "Documentary"),
        Category("cinematic", "Cinematic"),
        Category("action", "Dynamic & Action"),
        Category("nature", "Nature & Travel"),
        Category("social", "Social Media"),
        Category("minimal", "Minimal & Professional")
    )

    private val families = listOf(
        "Slow Push", "Slow Pull", "Left Pan", "Right Pan",
        "Upward Tilt", "Downward Tilt", "Orbit", "Handheld Drift"
    )
    private val variations = listOf("Micro", "Soft", "Gentle", "Smooth", "Subtle", "Balanced", "Standard", "Bold", "Strong", "Dynamic", "Wide", "Deep", "Extended", "Cinematic", "Dramatic", "Ultra", "Slow", "Rapid", "Signature")
    private val categoryNames = mapOf(
        "documentary" to listOf("Evidence Reveal", "Archive Drift", "Interview Focus", "Research Sweep", "Historic Push", "Map Journey", "Portrait Hold", "Field Report"),
        "cinematic" to listOf("Epic Reveal", "Hero Push", "Anamorphic Drift", "Suspense Crawl", "Dramatic Orbit", "Close-up Pull", "Scene Glide", "Finale Rise"),
        "action" to listOf("Impact Zoom", "Chase Pan", "Rapid Sweep", "Power Orbit", "Adrenaline Push", "Combat Shake", "Speed Tilt", "Momentum Pull"),
        "nature" to listOf("Landscape Glide", "Mountain Rise", "Ocean Drift", "Forest Sweep", "Wildlife Focus", "Sunrise Reveal", "Skyward Pan", "Waterfall Flow"),
        "social" to listOf("Hook Zoom", "Beat Push", "Punch In", "Swipe Pan", "Creator Focus", "Product Reveal", "Loop Drift", "Trend Snap"),
        "minimal" to listOf("Clean Push", "Presentation Drift", "Product Focus", "Soft Parallax", "Steady Pan", "Corporate Glide", "Detail Reveal", "Quiet Pull")
    )
    // 8 motion families × 19 genuinely different strength profiles = 152 possible
    // combinations. Keep 150 per category so every entry has a distinct applied transform.
    val effects: List<MotionEffect> = categories.flatMapIndexed { categoryIndex, category ->
        (0 until 150).map { index ->
            val family = index / variations.size
            val variation = index % variations.size
            val title = categoryNames.getValue(category.id)[family] + " " + variations[variation]
            MotionEffect(
                id = "${category.id}_${(index + 1).toString().padStart(3, '0')}",
                name = title,
                categoryId = category.id,
                categoryTitle = category.title,
                targetLabel = "AUTO FULL VIDEO · SCENE-SPECIFIC",
                family = (family + categoryIndex) % families.size,
                variation = variation
            )
        }
    }

    data class SceneRange(val startMs: Long, val endMs: Long) {
        val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)
    }

    /**
     * Builds non-overlapping source-time ranges from detected cuts. Invalid, duplicate,
     * out-of-clip and unsorted boundaries are discarded deterministically.
     */
    fun sceneRanges(startMs: Long, endMs: Long, boundaries: List<Long>): List<SceneRange> {
        if (startMs < 0L || endMs <= startMs) return emptyList()
        val cuts = boundaries.asSequence()
            .filter { it > startMs && it < endMs }
            .distinct()
            .sorted()
            .toList()
        val points = listOf(startMs) + cuts + endMs
        return points.zipWithNext { start, end -> SceneRange(start, end) }
            .filter { it.endMs > it.startMs }
    }

    fun sceneRangeAt(ranges: List<SceneRange>, sourceTimeMs: Long): SceneRange? =
        ranges.firstOrNull { sourceTimeMs >= it.startMs && sourceTimeMs < it.endMs }

    val styles = listOf(
        "Cinematic Push", "Cinematic Pull", "Pan Left", "Pan Right",
        "Tilt Up", "Tilt Down", "Orbit Left", "Orbit Right",
        "Ken Burns", "Dynamic Zoom", "Documentary Drift", "Subtle Handheld", "Static"
    )

    fun effectsForCategory(categoryId: String): List<MotionEffect> = effects.filter { it.categoryId == categoryId }
    fun effectById(id: String): MotionEffect? = effects.firstOrNull { it.id == id }

    fun recommendEffect(categoryId: String, sceneDurationMs: Long, luminanceDifference: Float, colorDifference: Float, sceneIndex: Int): MotionEffect {
        val available = effectsForCategory(categoryId).ifEmpty { effectsForCategory("documentary") }
        val motionScore = luminanceDifference.coerceIn(0f, 1f) * 0.4f + colorDifference.coerceIn(0f, 1f) * 0.6f
        val durationClass = when {
            sceneDurationMs < 1800L -> 2
            sceneDurationMs < 4000L -> 1
            sceneDurationMs > 9000L -> 3
            else -> 0
        }
        val motionClass = when {
            motionScore >= 0.62f -> 2
            motionScore >= 0.34f -> 1
            else -> 0
        }
        val categoryBias = when (categoryId) {
            "action" -> 2
            "cinematic" -> 1
            "minimal" -> 3
            else -> 0
        }
        val family = (durationClass + motionClass + categoryBias + sceneIndex) % 8
        val variation = Math.floorMod((sceneDurationMs / 1700L).toInt() + (motionScore * 19f).toInt() + sceneIndex, variations.size)
        return available[Math.floorMod(family * variations.size + variation.coerceIn(0, variations.lastIndex), available.size)]
    }

    /**
     * Returns normalized progress using absolute source-media timestamps.
     * Preview and export both call this helper so trims and manual splits
     * cannot restart or accelerate an automatically applied clip motion.
     */
    fun progressAtSourceTime(sourceTimeMs: Long, clipStartMs: Long, clipDurationMs: Long): Float {
        require(clipStartMs >= 0L) { "Clip start cannot be negative." }
        require(clipDurationMs > 0L) { "Clip duration must be positive." }
        val elapsedMs = if (sourceTimeMs <= clipStartMs) 0L else sourceTimeMs - clipStartMs
        return (elapsedMs.toDouble() / clipDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun evaluate(style: String, progress: Float, intensity: Float): Transform {
        val effect = effectById(style)
        if (effect != null) return evaluateEffect(effect, progress, intensity)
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

    private fun evaluateEffect(effect: MotionEffect, progress: Float, intensity: Float): Transform {
        val t = progress.coerceIn(0f, 1f)
        val strength = intensity.coerceIn(0f, 1f)
        if (strength <= 0f) return Transform(1f, 0f, 0f, 0f)
        val smooth = (1f - cos(t * PI.toFloat())) / 2f
        val wave = sin(t * 2f * PI.toFloat() * (1f + effect.variation * 0.12f))
        val variationScale = (0.42f + effect.variation.coerceIn(0, 18) * 0.065f)
        val categoryScale = when (effect.categoryId) {
            "documentary" -> 0.62f
            "cinematic" -> 1.08f
            "action" -> 1.38f
            "nature" -> 0.82f
            "social" -> 1.22f
            else -> 0.48f
        }
        val amount = strength * variationScale * categoryScale
        val push = 0.035f + 0.095f * amount
        val pan = 0.018f + 0.075f * amount
        val tilt = 0.015f + 0.065f * amount
        val orbit = 0.35f + 1.55f * amount
        return when (effect.family) {
            0 -> Transform(1f + push * smooth, 0f, 0f, 0f)
            1 -> Transform(1f + push * (1f - smooth), 0f, 0f, 0f)
            2 -> Transform(1f + pan * 0.45f, pan * (1f - 2f * smooth), 0f, 0f)
            3 -> Transform(1f + pan * 0.45f, -pan * (1f - 2f * smooth), 0f, 0f)
            4 -> Transform(1f + tilt * 0.5f, 0f, tilt * (1f - 2f * smooth), 0f)
            5 -> Transform(1f + tilt * 0.5f, 0f, -tilt * (1f - 2f * smooth), 0f)
            6 -> Transform(1f + push * smooth, pan * 0.55f * (1f - 2f * smooth), tilt * 0.35f * wave, orbit * smooth)
            else -> Transform(1f + 0.012f * amount, pan * 0.12f * wave, tilt * 0.12f * cos(t * 2f * PI.toFloat()), 0.18f * amount * wave)
        }
    }
}
