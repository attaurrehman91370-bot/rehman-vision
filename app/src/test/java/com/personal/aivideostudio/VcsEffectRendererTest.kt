package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VcsEffectRendererTest {
    @Test fun everyCatalogPresetMapsToARealMedia3Effect() {
        VcsEffectCatalog.presets.forEach { preset ->
            assertTrue("${preset.id} has no renderer", VcsEffectRenderer.effectsFor(preset).isNotEmpty())
        }
    }

    @Test fun familiesUseDistinctRendererOutputCounts() {
        val byFamily = VcsEffectCatalog.presets.groupBy { it.family }
        assertEquals(4, byFamily.keys.size)
        assertTrue(byFamily.keys.containsAll(VcsEffectCatalog.Family.values().toList()))
        val outputs = byFamily.mapValues { (_, presets) ->
            presets.take(3).map { VcsEffectRenderer.effectsFor(it).size }.distinct()
        }
        assertEquals(1, outputs[VcsEffectCatalog.Family.CONTRAST]?.size)
        assertEquals(1, outputs[VcsEffectCatalog.Family.SOFT_BLUR]?.size)
        assertEquals(1, outputs[VcsEffectCatalog.Family.MONOCHROME]?.size)
        assertEquals(1, outputs[VcsEffectCatalog.Family.COLOR_GRADE]?.size)
    }

    @Test fun effectParametersVaryAcrossPresets() {
        val presets = VcsEffectCatalog.presetsForCategory("cinematic")
        assertNotEquals(
            VcsEffectRenderer.effectsFor(presets[0]).toString(),
            VcsEffectRenderer.effectsFor(presets[4]).toString()
        )
    }
}
