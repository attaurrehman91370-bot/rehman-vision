package com.personal.aivideostudio

internal object AutoMotionVisualClassifier {
    data class Label(val text: String, val confidence: Float)
    data class Match(val categoryId: String, val confidence: Float, val evidence: List<String>)

    private val categoryTerms = linkedMapOf(
        "nature" to setOf("nature", "tree", "plant", "flower", "mountain", "sky", "water", "ocean", "forest", "animal", "bird", "landscape", "sunset", "beach", "river", "lake", "sea", "grass", "wildlife"),
        "action" to setOf("sport", "sports", "vehicle", "car", "motorcycle", "bicycle", "running", "dance", "game", "athlete", "ball", "train", "aircraft", "racing", "skateboard", "fitness"),
        "social" to setOf("person", "people", "face", "selfie", "fashion", "food", "restaurant", "event", "group", "human", "baby", "portrait", "wedding", "crowd"),
        "minimal" to setOf("document", "text", "screen", "laptop", "computer", "product", "office", "table", "furniture", "book", "design", "workspace", "appliance"),
        "cinematic" to setOf("building", "architecture", "city", "night", "stage", "skyline", "street", "bridge", "monument", "vehicle", "landmark", "interior"),
        "documentary" to setOf("map", "history", "newspaper", "diagram", "chart", "museum", "statue", "education", "classroom")
    )
    private val islamicTerms = setOf("mosque", "minaret", "crescent", "calligraphy", "quran", "prayer", "islamic", "arabic calligraphy")
    private val natureTerms = categoryTerms.getValue("nature")

    fun recommend(labels: List<Label>, fallbackCategory: String = "documentary"): Match {
        val scores = categoryTerms.keys.associateWith { 0f }.toMutableMap()
        val evidence = categoryTerms.keys.associateWith { mutableListOf<String>() }
        labels.asSequence()
            .filter { it.confidence.isFinite() && it.confidence >= 0.25f }
            .forEach { label ->
                val normalized = label.text.trim().lowercase()
                if (normalized.isNotEmpty()) categoryTerms.forEach { (category, terms) ->
                    if (normalized in terms) {
                        scores[category] = (scores[category] ?: 0f) + label.confidence.coerceIn(0f, 1f)
                        evidence.getValue(category).add(normalized)
                    }
                }
            }
        val best = scores.maxByOrNull { it.value }
        if (best == null || best.value < 0.25f) {
            val safeFallback = fallbackCategory.takeIf { it in categoryTerms } ?: "documentary"
            return Match(safeFallback, 0f, emptyList())
        }
        return Match(best.key, best.value.coerceIn(0f, 1f), evidence.getValue(best.key).distinct())
    }

    fun recommendAnimationCategory(labels: List<Label>): String {
        val confident = labels.filter { it.confidence.isFinite() && it.confidence >= 0.25f }
            .map { it.text.trim().lowercase() }.toSet()
        return when {
            confident.any { it in islamicTerms } -> "Islamic"
            confident.any { it in natureTerms } -> "Nature"
            else -> "Documentary"
        }
    }
}
