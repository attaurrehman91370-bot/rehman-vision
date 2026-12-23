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
        assertEquals("Dissolve", AutoTransitionSuggestion.suggest(0.1f, 0.6f))
    }

    @Test fun moderateColorChangeSuggestsDissolve() {
        assertEquals("Dissolve", AutoTransitionSuggestion.suggest(0.1f, 0.4f))
    }

    @Test fun moderateBrightnessChangeSuggestsDissolve() {
        assertEquals("Dissolve", AutoTransitionSuggestion.suggest(0.25f, 0.1f))
    }

    @Test fun similarFramesKeepNaturalCutWithoutForcedTransition() {
        assertEquals("None", AutoTransitionSuggestion.suggest(0.05f, 0.1f))
    }

    @Test fun invalidMetricsAreHandledSafelyWithoutInventingMotion() {
        assertEquals("None", AutoTransitionSuggestion.suggest(Float.NaN, Float.POSITIVE_INFINITY))
    }

    @Test fun regenerationDoesNotForceAnUnsuitableAlternative() {
        assertEquals(
            AutoTransitionSuggestion.suggest(0.05f, 0.1f, 0),
            AutoTransitionSuggestion.suggest(0.05f, 0.1f, 1)
        )
    }
}
