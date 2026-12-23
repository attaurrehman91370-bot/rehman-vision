package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionCompositorMathTest {
    private val window = TransitionTimelinePlanner.TransitionWindow(
        boundaryIndex = 0,
        name = "Fade",
        startMs = 4_000L,
        endMs = 5_000L
    )

    @Test fun mainSequenceFadesOutAsTopLayerDuringTransition() {
        assertEquals(1f, TransitionCompositorMath.alphaForInput(0, 3_999_000L, listOf(window)), 0f)
        assertEquals(1f, TransitionCompositorMath.alphaForInput(0, 4_000_000L, listOf(window)), 0f)
        assertEquals(0.5f, TransitionCompositorMath.alphaForInput(0, 4_500_000L, listOf(window)), 0.0001f)
        assertEquals(0.001f, TransitionCompositorMath.alphaForInput(0, 4_999_000L, listOf(window)), 0.0001f)
        assertEquals(1f, TransitionCompositorMath.alphaForInput(0, 5_000_000L, listOf(window)), 0f)
    }

    @Test fun incomingSequenceRemainsOpaqueUnderFadingMainLayer() {
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 3_999_000L, listOf(window)), 0f)
        assertEquals(1f, TransitionCompositorMath.alphaForInput(1, 4_000_000L, listOf(window)), 0f)
        assertEquals(1f, TransitionCompositorMath.alphaForInput(1, 4_500_000L, listOf(window)), 0f)
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 5_000_000L, listOf(window)), 0f)
    }

    @Test fun independentVideoOverlayInputsRemainVisible() {
        assertEquals(1f, TransitionCompositorMath.alphaForInput(2, 4_500_000L, listOf(window)), 0f)
    }

    @Test fun firstVideoOverlayRemainsVisibleWhenNoTransitionOverlayExists() {
        assertEquals(1f, TransitionCompositorMath.alphaForInput(1, 0L, emptyList(), false), 0f)
    }
}
