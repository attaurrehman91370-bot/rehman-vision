package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoTransitionSuggestionTest {
    @Test fun strongBrightnessChangeSuggestsFade() {
        assertEquals("Fade", AutoTransitionSuggestion.suggest(0.5f, 0.1f))
    }

    @Test fun strongColorChangeSuggestsFlash() {
        assertEquals("Flash", AutoTransitionSuggestion.suggest(0.1f, 0.6f))
    }

    @Test fun moderateColorChangeSuggestsDissolve() {
        assertEquals("Dissolve", AutoTransitionSuggestion.suggest(0.1f, 0.4f))
    }

    @Test fun moderateBrightnessChangeSuggestsSlide() {
        assertEquals("Slide", AutoTransitionSuggestion.suggest(0.25f, 0.1f))
    }

    @Test fun similarFramesSuggestZoom() {
        assertEquals("Zoom", AutoTransitionSuggestion.suggest(0.05f, 0.1f))
    }

    @Test fun regenerationKeepsAlternativesAppropriateForSimilarFrames() {
        assertEquals("Zoom", AutoTransitionSuggestion.suggest(0.05f, 0.1f, 0))
        assertEquals("Slide", AutoTransitionSuggestion.suggest(0.05f, 0.1f, 1))
        assertEquals("Dissolve", AutoTransitionSuggestion.suggest(0.05f, 0.1f, 2))
    }

    @Test fun invalidMetricsAreHandledSafely() {
        assertEquals("Zoom", AutoTransitionSuggestion.suggest(Float.NaN, Float.POSITIVE_INFINITY))
    }

    @Test fun regenerationCanOfferAnAlternative() {
        val first = AutoTransitionSuggestion.suggest(0.5f, 0.1f, 0)
        val regenerated = AutoTransitionSuggestion.suggest(0.5f, 0.1f, 1)
        assertTrue(first != regenerated)
    }
}
