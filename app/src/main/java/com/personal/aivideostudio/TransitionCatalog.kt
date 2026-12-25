package com.personal.aivideostudio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * A fixed, searchable library of 400 independently parameterized transitions.
 * Each family has 20 strength/timing profiles. Preview and export consume the
 * same evaluated transform so a catalog item never becomes a display-only alias.
 */
internal object TransitionCatalog {
    data class Family(
        val id: String,
        val title: String,
        val categoryId: String
    )

    data class Category(val id: String, val title: String)

    data class Definition(
        val id: String,
        val name: String,
        val categoryId: String,
        val familyId: String,
        val variant: Int,
        val intensity: Float
    )

    data class Presentation(
        val alpha: Float,
        val scaleX: Float,
        val scaleY: Float,
        val anchorX: Float,
        val anchorY: Float
    )

    val categories = listOf(
        Category("blend", "Blend & Light"),
        Category("zoom", "Zoom & Reveal"),
        Category("directional", "Directional"),
        Category("push", "Push"),
        Category("motion", "Motion")
    )

    val families = listOf(
        Family("fade", "Fade", "blend"),
        Family("dissolve", "Dissolve", "blend"),
        Family("cross_zoom", "Cross Zoom", "blend"),
        Family("flash", "Flash", "blend"),
        Family("zoom_in", "Zoom In", "zoom"),
        Family("zoom_out", "Zoom Out", "zoom"),
        Family("iris_in", "Iris In", "zoom"),
        Family("iris_out", "Iris Out", "zoom"),
        Family("slide_left", "Slide Left", "directional"),
        Family("slide_right", "Slide Right", "directional"),
        Family("slide_up", "Slide Up", "directional"),
        Family("slide_down", "Slide Down", "directional"),
        Family("push_left", "Push Left", "push"),
        Family("push_right", "Push Right", "push"),
        Family("push_up", "Push Up", "push"),
        Family("push_down", "Push Down", "push"),
        Family("drift_left", "Drift Left", "motion"),
        Family("drift_right", "Drift Right", "motion"),
        Family("bounce", "Bounce", "motion"),
        Family("pulse", "Pulse", "motion")
    )

    private val variantNames = listOf(
        "Soft", "Gentle", "Subtle", "Smooth", "Calm",
        "Light", "Balanced", "Clean", "Classic", "Medium",
        "Strong", "Bold", "Dynamic", "Deep", "Wide",
        "Dramatic", "Intense", "Rapid", "Extended", "Max"
    )

    val all: List<Definition> = families.flatMap { family ->
        variantNames.mapIndexed { index, variantName ->
            val variant = index + 1
            Definition(
                id = "${family.id}_${variant.toString().padStart(2, '0')}",
                name = "${family.title} · $variantName",
                categoryId = family.categoryId,
                familyId = family.id,
                variant = variant,
                intensity = 0.30f + index * 0.047f
            )
        }
    }

    init {
        check(all.size == 400)
        check(all.map { it.id }.distinct().size == 400)
        check(all.map { it.name }.distinct().size == 400)
    }

    fun find(nameOrId: String?): Definition? {
        if (nameOrId.isNullOrBlank()) return null
        return all.firstOrNull { it.id.equals(nameOrId, true) || it.name.equals(nameOrId, true) }
            ?: legacy(nameOrId)
    }

    fun search(query: String, categoryId: String = "all"): List<Definition> {
        val normalized = query.trim().lowercase()
        return all.filter { definition ->
            (categoryId == "all" || definition.categoryId == categoryId) &&
                (normalized.isEmpty() ||
                    definition.name.lowercase().contains(normalized) ||
                    definition.id.lowercase().contains(normalized) ||
                    definition.categoryId.lowercase().contains(normalized))
        }
    }

    fun legacy(name: String): Definition? {
        val normalized = name.trim().lowercase()
        val familyId = families.firstOrNull { it.title.lowercase() == normalized }?.id
            ?: when (normalized) {
                "slide" -> "slide_left"
                "zoom" -> "zoom_in"
                else -> return null
            }
        return all.first { it.familyId == familyId && it.variant == 7 }
    }

    /** Progress is measured from 0 (incoming hidden/off-canvas) to 1 (settled). */
    fun evaluate(definition: Definition, progress: Float): Presentation {
        val p = progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val strength = definition.intensity
        val smooth = (1f - cos(PI.toFloat() * p)) * 0.5f
        val easeIn = p * p
        val easeOut = 1f - (1f - p) * (1f - p)
        val overshoot = (p + sin(p * PI.toFloat() * 2f) * 0.045f * strength).coerceIn(0f, 1.08f)
        val alpha = when (definition.familyId) {
            "fade" -> p.toDouble().pow((1.8f - strength * 0.55f).toDouble()).toFloat()
            "dissolve" -> p.toDouble().pow((0.72f + (1.55f - strength) * 0.55f).toDouble()).toFloat()
            "flash" -> (p * (1f + strength * 0.35f)).coerceIn(0f, 1f)
            "cross_zoom" -> smooth
            else -> 1f
        }
        val scaleX: Float
        val scaleY: Float
        val anchorX: Float
        val anchorY: Float
        when (definition.familyId) {
            "cross_zoom" -> {
                val startScale = (0.62f - (strength - 0.30f) * 0.20f).coerceIn(0.35f, 0.75f)
                scaleX = startScale + (1f - startScale) * smooth
                scaleY = scaleX
                anchorX = 0f; anchorY = 0f
            }
            "zoom_in", "iris_in" -> {
                val start = if (definition.familyId == "iris_in") 0.18f + (1.3f - strength) * 0.25f else 0.72f - 0.22f * strength
                scaleX = start + (1f - start) * easeOut
                scaleY = scaleX
                anchorX = 0f; anchorY = 0f
            }
            "zoom_out", "iris_out" -> {
                val end = if (definition.familyId == "iris_out") 0.35f + strength * 0.45f else 1.28f + 0.22f * strength
                scaleX = end + (1f - end) * easeIn
                scaleY = scaleX
                anchorX = 0f; anchorY = 0f
            }
            "slide_left" -> {
                scaleX = 1f; scaleY = 1f
                anchorX = (1f - easeOut) * strength
                anchorY = 0f
            }
            "slide_right" -> {
                scaleX = 1f; scaleY = 1f
                anchorX = -(1f - easeOut) * strength
                anchorY = 0f
            }
            "slide_up" -> {
                scaleX = 1f; scaleY = 1f
                anchorX = 0f; anchorY = -(1f - easeOut) * strength
            }
            "slide_down" -> {
                scaleX = 1f; scaleY = 1f
                anchorX = 0f; anchorY = (1f - easeOut) * strength
            }
            "push_left" -> {
                scaleX = 1f + (1f - p) * 0.08f * strength
                scaleY = scaleX
                anchorX = (1f - smooth) * strength * 0.7f; anchorY = 0f
            }
            "push_right" -> {
                scaleX = 1f + (1f - p) * 0.08f * strength
                scaleY = scaleX
                anchorX = -(1f - smooth) * strength * 0.7f; anchorY = 0f
            }
            "push_up" -> {
                scaleX = 1f + (1f - p) * 0.08f * strength
                scaleY = scaleX
                anchorX = 0f; anchorY = -(1f - smooth) * strength * 0.7f
            }
            "push_down" -> {
                scaleX = 1f + (1f - p) * 0.08f * strength
                scaleY = scaleX
                anchorX = 0f; anchorY = (1f - smooth) * strength * 0.7f
            }
            "drift_left" -> {
                scaleX = 1f + 0.12f * strength * (1f - p)
                scaleY = scaleX
                anchorX = (1f - p) * 0.28f * strength; anchorY = 0f
            }
            "drift_right" -> {
                scaleX = 1f + 0.12f * strength * (1f - p)
                scaleY = scaleX
                anchorX = -(1f - p) * 0.28f * strength; anchorY = 0f
            }
            "bounce" -> {
                scaleX = 0.82f + 0.18f * overshoot
                scaleY = 0.82f + 0.18f * overshoot
                anchorX = 0f; anchorY = (1f - overshoot) * 0.12f * strength
            }
            "pulse" -> {
                val pulse = sin(p * PI.toFloat())
                scaleX = 1f + pulse * 0.18f * strength
                scaleY = 1f + pulse * 0.18f * strength
                anchorX = 0f; anchorY = 0f
            }
            else -> {
                scaleX = 1f; scaleY = 1f
                anchorX = 0f; anchorY = 0f
            }
        }
        return Presentation(
            alpha = alpha.coerceIn(0f, 1f),
            scaleX = scaleX.coerceIn(0.1f, 2.5f),
            scaleY = scaleY.coerceIn(0.1f, 2.5f),
            anchorX = anchorX.coerceIn(-1f, 1f),
            anchorY = anchorY.coerceIn(-1f, 1f)
        )
    }

    /** Selects a catalog entry from bounded visual-change evidence; no-analysis uses Fade. */
    fun recommend(metrics: AutoTransitionSuggestion.VisualMetrics?, categoryId: String = "all"): Definition {
        if (metrics == null) {
            if (categoryId == "all") return legacy("Fade")!!
            val family = families.firstOrNull { it.categoryId == categoryId } ?: return legacy("Fade")!!
            return all.first { it.familyId == family.id && it.variant == 7 }
        }
        val luma = metrics.luminanceDifference.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val color = metrics.colorDifference.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val horizontal = metrics.horizontalChange.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val vertical = metrics.verticalChange.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val center = metrics.centerChange.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val edge = metrics.edgeChange.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val recommendedFamily = when {
            luma > 0.38f && color > 0.42f -> "flash"
            luma > 0.38f -> "fade"
            maxOf(horizontal, vertical) > 0.24f && maxOf(horizontal, vertical) > minOf(horizontal, vertical) * 1.45f ->
                if (horizontal >= vertical) "slide_left" else "slide_up"
            center > 0.24f && edge > 0.12f && center > edge * 1.5f -> "cross_zoom"
            luma > 0.2f || color > 0.25f -> "dissolve"
            else -> "fade"
        }
        val family = if (categoryId == "all" || families.any { it.id == recommendedFamily && it.categoryId == categoryId }) {
            recommendedFamily
        } else when (categoryId) {
            "blend" -> if (luma > 0.38f) "flash" else if (center > edge) "cross_zoom" else "dissolve"
            "zoom" -> if (center >= edge) "zoom_in" else "zoom_out"
            "directional" -> if (horizontal >= vertical) "slide_left" else "slide_up"
            "push" -> if (horizontal >= vertical) "push_left" else "push_up"
            "motion" -> if (horizontal > vertical) "drift_left" else if (center > edge) "pulse" else "bounce"
            else -> recommendedFamily
        }
        val evidence = (luma + color + horizontal + vertical + center + edge) / 6f
        val variant = (7 + (evidence * 12f).toInt()).coerceIn(1, 20)
        return all.first { it.familyId == family && it.variant == variant }
    }
}
