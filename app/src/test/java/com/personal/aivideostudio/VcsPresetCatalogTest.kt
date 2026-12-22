package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VcsPresetCatalogTest {
    @Test
    fun filterLibraryContainsExactlyFiftyUniquePresets() {
        assertEquals(50, VcsPresetCatalog.filters.size)
        assertEquals(50, VcsPresetCatalog.filters.map { it.name }.distinct().size)
        assertTrue(VcsPresetCatalog.filters.all { it.name.isNotBlank() && it.category.isNotBlank() })
    }

    @Test
    fun animationLibraryContainsFiftyPresetsForEachType() {
        assertEquals(150, VcsPresetCatalog.animations.size)
        assertEquals(150, VcsPresetCatalog.animations.map { it.name }.distinct().size)
        assertEquals(50, VcsPresetCatalog.animations.count { it.kind == "In" })
        assertEquals(50, VcsPresetCatalog.animations.count { it.kind == "Out" })
        assertEquals(50, VcsPresetCatalog.animations.count { it.kind == "Combo" })
        assertTrue(VcsPresetCatalog.animations.all {
            it.category in listOf("Documentary", "Islamic", "Nature") && it.motion.isNotBlank()
        })
    }

    @Test
    fun soundLibraryContainsFiftyValidPresets() {
        assertEquals(50, VcsPresetCatalog.sounds.size)
        assertEquals(50, VcsPresetCatalog.sounds.map { it.name }.distinct().size)
        assertTrue(VcsPresetCatalog.sounds.all {
            it.name.isNotBlank() && it.category.isNotBlank() &&
                it.startHz > 0.0 && it.endHz > 0.0 && it.durationMs in 50..5000
        })
    }
}
