package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VcsEffectCatalogTest {
    @Test fun catalogHasSixCategoriesAndOneHundredFiftyPresetsEach() {
        assertEquals(6, VcsEffectCatalog.categories.size)
        VcsEffectCatalog.categories.forEach { category ->
            val entries = VcsEffectCatalog.presetsForCategory(category.id)
            assertEquals(150, entries.size)
            assertEquals(150, entries.map { it.id }.distinct().size)
            assertTrue(entries.all { it.categoryId == category.id })
        }
        assertEquals(900, VcsEffectCatalog.presets.size)
        assertEquals(900, VcsEffectCatalog.presets.map { it.id }.distinct().size)
    }

    @Test fun presetsHaveRealRendererFamiliesAndBoundedParameters() {
        assertEquals(10, VcsEffectCatalog.Family.values().distinct().size)
        assertTrue(VcsEffectCatalog.presets.all {
            it.intensity in 0.12f..0.95f && it.secondary in -0.7f..0.7f
        })
    }

    @Test fun entriesDifferInFamilyAndParameters() {
        val entries = VcsEffectCatalog.presetsForCategory("cinematic")
        assertEquals(10, entries.take(10).map { it.family }.distinct().size)
        assertNotEquals(entries[0].intensity, entries[10].intensity)
        assertNotEquals(entries[0].seed, entries[1].seed)
    }

    @Test fun lookupReturnsOnlyExactPresetId() {
        val preset = VcsEffectCatalog.presets.first()
        assertEquals(preset, VcsEffectCatalog.find(preset.id))
        assertTrue(VcsEffectCatalog.find("missing") == null)
    }
}
