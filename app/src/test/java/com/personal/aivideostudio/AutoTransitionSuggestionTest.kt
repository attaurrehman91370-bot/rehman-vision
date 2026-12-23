package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoTransitionSuggestionTest {
    private fun metrics(
        luma: Float = 0.05f,
        color: Float = 0.10f,
        horizontal: Float = 0.05f,
        vertical: Float = 0.05f,
        center: Float = 0.05f,
        edge: Float = 0.05f
    ) = AutoTransitionSuggestion.VisualMetrics(luma, color, horizontal, vertical, center, edge)

    @Test fun strongBrightnessAndColorChangeSuggestsFlashFamily() {
        assertEquals("flash", TransitionCatalog.find(AutoTransitionSuggestion.suggest(metrics(luma = 0.34f, color = 0.55f)))?.familyId)
    }

    @Test fun strongBrightnessChangeSuggestsFadeFamily() {
        assertEquals("fade", TransitionCatalog.find(AutoTransitionSuggestion.suggest(metrics(luma = 0.48f, color = 0.10f)))?.familyId)
    }

    @Test fun dominantHorizontalChangeSuggestsLeftSlideFamily() {
        assertEquals("slide_left", TransitionCatalog.find(AutoTransitionSuggestion.suggest(metrics(horizontal = 0.42f, vertical = 0.12f)))?.familyId)
    }

    @Test fun dominantVerticalChangeSuggestsUpSlideFamily() {
        assertEquals("slide_up", TransitionCatalog.find(AutoTransitionSuggestion.suggest(metrics(horizontal = 0.10f, vertical = 0.38f)))?.familyId)
    }

    @Test fun centerWeightedChangeSuggestsCrossZoomFamily() {
        assertEquals("cross_zoom", TransitionCatalog.find(AutoTransitionSuggestion.suggest(metrics(center = 0.42f, edge = 0.18f)))?.familyId)
    }

    @Test fun ambiguousOrInvalidFramesFallBackToFade() {
        assertEquals("fade", TransitionCatalog.find(AutoTransitionSuggestion.suggest(metrics()))?.familyId)
        assertEquals("fade", TransitionCatalog.find(AutoTransitionSuggestion.suggest(metrics(
            luma = Float.NaN, color = Float.POSITIVE_INFINITY,
            horizontal = Float.NaN, vertical = Float.NaN,
            center = Float.NaN, edge = Float.NaN
        )))?.familyId)
    }

    @Test fun legacyNamesResolveToCatalogProfilesAndUnknownNamesFallBack() {
        listOf("Fade", "Flash", "Slide", "Zoom", "Dissolve").forEach {
            assertTrue(TransitionCatalog.find(AutoTransitionSuggestion.normalize(it)) != null)
        }
        assertEquals(TransitionCatalog.legacy("Fade")!!.name, AutoTransitionSuggestion.normalize("Unknown"))
        assertEquals(TransitionCatalog.legacy("Fade")!!.name, AutoTransitionSuggestion.normalize(null))
    }
}
