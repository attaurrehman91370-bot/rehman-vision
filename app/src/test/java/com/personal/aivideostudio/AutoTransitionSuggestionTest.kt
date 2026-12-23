package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoTransitionSuggestionTest {
    @Test fun strongBrightnessChangeSuggestsFade() {
        assertEquals("Fade", AutoTransitionSuggestion.suggest(0.5f, 0.1f))
    }

    @Test fun strongBrightnessAndColorChangeSuggestsFlash() {
        assertEquals("Flash", AutoTransitionSuggestion.suggest(0.32f, 0.6f))
    }

    @Test fun strongColorChangeWithoutBrightnessSpikeSuggestsDissolve() {
        assertEquals("Fade", AutoTransitionSuggestion.suggest(0.1f, 0.6f))
    }

    @Test fun moderateColorChangeSuggestsDissolve() {
        assertEquals("Fade", AutoTransitionSuggestion.suggest(0.1f, 0.4f))
    }

    @Test fun moderateBrightnessChangeSuggestsDissolve() {
        assertEquals("Fade", AutoTransitionSuggestion.suggest(0.25f, 0.1f))
    }

    @Test fun similarFramesReceiveSubtleFallbackTransition() {
        assertEquals("Fade", AutoTransitionSuggestion.suggest(0.05f, 0.1f))
    }

    @Test fun invalidMetricsReceiveSafeFallbackTransition() {
        assertEquals("Fade", AutoTransitionSuggestion.suggest(Float.NaN, Float.POSITIVE_INFINITY))
    }

    @Test fun regenerationDoesNotForceAnUnsuitableAlternative() {
        assertEquals(
            AutoTransitionSuggestion.suggest(0.05f, 0.1f, 0),
            AutoTransitionSuggestion.suggest(0.05f, 0.1f, 1)
        )
    }

    @Test fun noneAndUnsupportedLegacyTransitionsNormalizeToFade() {
        assertEquals("Fade", AutoTransitionSuggestion.normalize("None"))
        assertEquals("Fade", AutoTransitionSuggestion.normalize("Dissolve"))
        assertEquals("Fade", AutoTransitionSuggestion.normalize("Unknown"))
        assertEquals("Fade", AutoTransitionSuggestion.normalize(null))
    }

    @Test fun supportedTransitionNamesRemainAvailable() {
        listOf("Fade", "Flash", "Slide", "Zoom").forEach { name ->
            assertEquals(name, AutoTransitionSuggestion.normalize(name))
        }
    }
}
