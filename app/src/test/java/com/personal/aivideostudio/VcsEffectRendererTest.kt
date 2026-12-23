package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VcsEffectRendererTest {
    @Test fun everyCatalogPresetMapsToARealMedia3Effect() {
        VcsEffectCatalog.presets.forEach { preset ->
            assertTrue("${preset.id} has no renderer", VcsEffectRenderer.effectsFor(preset).isNotEmpty())
        }
    }

    @Test fun allFourRendererFamiliesAreCovered() {
        val families = VcsEffectCatalog.presets.map { it.family }.distinct()
        assertEquals(4, families.size)
        families.forEach { family ->
            val preset = VcsEffectCatalog.presets.first { it.family == family }
            assertTrue(VcsEffectRenderer.effectsFor(preset).isNotEmpty())
        }
    }

    @Test fun parameterizedPresetsHaveDifferentSettings() {
        val presets = VcsEffectCatalog.presetsForCategory("cinematic")
        assertTrue(presets.map { it.intensity }.distinct().size > 10)
        assertTrue(presets.map { it.secondary }.distinct().size > 10)
        assertTrue(presets.map { it.seed }.distinct().size == 150)
    }
}
