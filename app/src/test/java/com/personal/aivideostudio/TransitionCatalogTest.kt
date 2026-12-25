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

    @Test fun autoRecommendationAlwaysRespectsSelectedCategory() {
        val metrics = AutoTransitionSuggestion.VisualMetrics(
            luminanceDifference = 0.55f,
            colorDifference = 0.62f,
            horizontalChange = 0.4f,
            verticalChange = 0.1f,
            centerChange = 0.3f,
            edgeChange = 0.1f
        )
        TransitionCatalog.categories.forEach { category ->
            val analyzed = TransitionCatalog.recommend(metrics, category.id)
            val fallback = TransitionCatalog.recommend(null, category.id)
            assertEquals(category.id, analyzed.categoryId)
            assertEquals(category.id, fallback.categoryId)
        }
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

    @Test fun everyProfileProducesFiniteBoundedTransformsAcrossTheWholeProgressRange() {
        val checkpoints = listOf(0f, 0.01f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 0.99f, 1f)
        TransitionCatalog.all.forEach { definition ->
            checkpoints.forEach { progress ->
                val value = TransitionCatalog.evaluate(definition, progress)
                assertTrue("${definition.name} alpha must be finite", value.alpha.isFinite())
                assertTrue("${definition.name} scaleX must be finite", value.scaleX.isFinite())
                assertTrue("${definition.name} scaleY must be finite", value.scaleY.isFinite())
                assertTrue("${definition.name} anchorX must be finite", value.anchorX.isFinite())
                assertTrue("${definition.name} anchorY must be finite", value.anchorY.isFinite())
                assertTrue(value.alpha in 0f..1f)
                assertTrue(value.scaleX in 0.1f..2.5f)
                assertTrue(value.scaleY in 0.1f..2.5f)
                assertTrue(value.anchorX in -1f..1f)
                assertTrue(value.anchorY in -1f..1f)
            }
        }
    }

    @Test fun nonFiniteProgressSafelyResetsToInitialTransitionFrame() {
        TransitionCatalog.all.forEach { definition ->
            val initial = TransitionCatalog.evaluate(definition, 0f)
            listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { invalid ->
                val actual = TransitionCatalog.evaluate(definition, invalid)
                assertEquals(initial.alpha, actual.alpha, 0f)
                assertEquals(initial.scaleX, actual.scaleX, 0f)
                assertEquals(initial.scaleY, actual.scaleY, 0f)
                assertEquals(initial.anchorX, actual.anchorX, 0f)
                assertEquals(initial.anchorY, actual.anchorY, 0f)
            }
        }
    }
}
