package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionCatalogTest {
    @Test fun catalogContainsFourHundredUniqueFunctionalDefinitions() {
        assertEquals(400, TransitionCatalog.all.size)
        assertEquals(400, TransitionCatalog.all.map { it.id }.distinct().size)
        assertEquals(400, TransitionCatalog.all.map { it.name }.distinct().size)
        val signatures = TransitionCatalog.all.map { definition ->
            listOf(0.2f, 0.43f, 0.71f, 0.9f).joinToString("|") { progress ->
                val value = TransitionCatalog.evaluate(definition, progress)
                listOf(value.alpha, value.scaleX, value.scaleY, value.anchorX, value.anchorY)
                    .joinToString(",") { "%.5f".format(java.util.Locale.US, it) }
            }
        }
        assertEquals("Every catalog item must render a distinct multi-frame transform.", 400, signatures.distinct().size)
    }

    @Test fun categoriesAndSearchReturnOnlyMatchingDefinitions() {
        assertEquals(5, TransitionCatalog.categories.size)
        assertEquals(80, TransitionCatalog.search("", "blend").size)
        assertTrue(TransitionCatalog.search("Slide Left").isNotEmpty())
        assertTrue(TransitionCatalog.search("not-a-transition").isEmpty())
    }

    @Test fun everyFlashCatalogProfileResolvesToFlashFamily() {
        val flashProfiles = TransitionCatalog.search("Flash")
        assertEquals(20, flashProfiles.size)
        assertTrue(flashProfiles.all { TransitionCatalog.find(it.name)?.familyId == "flash" })
    }

    @Test fun legacyTransitionNamesResolveToWorkingCatalogProfiles() {
        listOf("Fade", "Flash", "Slide", "Zoom").forEach { legacy ->
            assertTrue(TransitionCatalog.find(legacy) != null)
        }
        assertNotEquals(TransitionCatalog.find("Fade")?.id, TransitionCatalog.find("Flash")?.id)
    }
}
