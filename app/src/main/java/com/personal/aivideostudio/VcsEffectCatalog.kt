package com.personal.aivideostudio

/**
 * Parameterized effect definitions. A catalog entry is not considered shipped until
 * EditorActivity maps its renderer family in both preview and export.
 */
internal object VcsEffectCatalog {
    data class Category(val id: String, val title: String)
    enum class Family {
        COLOR_GRADE, CONTRAST, SOFT_BLUR, VIGNETTE, FILM_GRAIN,
        LIGHT_LEAK, GLITCH, MONOCHROME, WARMTH, COOL_TONE
    }
    data class Preset(
        val id: String,
        val name: String,
        val categoryId: String,
        val family: Family,
        val intensity: Float,
        val secondary: Float,
        val seed: Int
    )

    val categories = listOf(
        Category("cinematic", "Cinematic"),
        Category("film", "Film & Retro"),
        Category("portrait", "Portrait"),
        Category("nature", "Nature"),
        Category("creative", "Creative"),
        Category("documentary", "Documentary")
    )

    private val familyCycle = listOf(
        Family.COLOR_GRADE, Family.CONTRAST, Family.SOFT_BLUR,
        Family.VIGNETTE, Family.FILM_GRAIN, Family.LIGHT_LEAK,
        Family.GLITCH, Family.MONOCHROME, Family.WARMTH, Family.COOL_TONE
    )

    private val descriptors = mapOf(
        "cinematic" to listOf("Cinema", "Anamorphic", "Dramatic", "Epic", "Noir", "Teal"),
        "film" to listOf("Film", "Vintage", "Analog", "Grain", "Retro", "Print"),
        "portrait" to listOf("Portrait", "Skin", "Soft", "Beauty", "Studio", "Natural"),
        "nature" to listOf("Nature", "Forest", "Ocean", "Sunlight", "Earth", "Fresh"),
        "creative" to listOf("Creative", "Neon", "Prism", "Dream", "Electric", "Surreal"),
        "documentary" to listOf("Documentary", "Archive", "Neutral", "Field", "Historic", "Report")
    )

    val presets: List<Preset> = categories.flatMap { category ->
        (0 until 150).map { index ->
            val family = familyCycle[index % familyCycle.size]
            val strengthStep = index / familyCycle.size
            val intensity = (0.12f + strengthStep * 0.055f + (index % 3) * 0.0125f).coerceIn(0.12f, 0.95f)
            val secondary = (((index * 7) % 29) - 14) / 20f
            val descriptor = descriptors.getValue(category.id)[index % 6]
            val familyLabel = family.name.lowercase().replace('_', ' ')
            Preset(
                id = "${category.id}.${family.name.lowercase()}.${index.toString().padStart(3, '0')}",
                name = "${descriptor} ${familyLabel.replaceFirstChar { it.uppercase() }} ${(index + 1).toString().padStart(3, '0')}",
                categoryId = category.id,
                family = family,
                intensity = intensity,
                secondary = secondary,
                seed = (category.id.hashCode() * 31 + index)
            )
        }
    }

    fun presetsForCategory(categoryId: String): List<Preset> =
        presets.filter { it.categoryId == categoryId }

    fun find(id: String): Preset? = presets.firstOrNull { it.id == id }
}
