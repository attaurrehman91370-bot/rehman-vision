package com.personal.aivideostudio

import org.junit.Assert.assertEquals\nimport org.junit.Assert.assertTrue
import org.junit.Test

class TransitionCompositorMathTest {
    private fun window(name: String = "Fade") =
        TransitionTimelinePlanner.TransitionWindow(0, name, 4_000L, 5_000L)

    @Test fun fadeCrossfadesIncomingLayerOverStableMainLayer() {
        val windows = listOf(window())
        assertEquals(1f, TransitionCompositorMath.alphaForInput(0, 4_500_000L, windows), 0f)
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 3_999_000L, windows), 0f)
        assertEquals(0.5f, TransitionCompositorMath.alphaForInput(1, 4_500_000L, windows), 0.0001f)
        assertEquals(1f, TransitionCompositorMath.alphaForInput(1, 4_999_000L, windows), 0.001f)
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 5_000_000L, windows), 0f)
    }

    @Test fun flashUsesIncomingCrossfadeWhileClipEffectSuppliesWhiteFlash() {
        val windows = listOf(window("Flash"))
        assertEquals(1f, TransitionCompositorMath.alphaForInput(0, 4_500_000L, windows), 0f)
        assertEquals(0.5f, TransitionCompositorMath.alphaForInput(1, 4_500_000L, windows), 0.0001f)
    }

    @Test fun slideMovesIncomingLayerFromRightToCenter() {
        val windows = listOf(window("Slide"))
        val start = TransitionCompositorMath.presentationForInput(1, 4_000_000L, windows)
        val middle = TransitionCompositorMath.presentationForInput(1, 4_500_000L, windows)
        val end = TransitionCompositorMath.presentationForInput(1, 4_999_000L, windows)
        assertEquals(1f, start.alpha, 0f)
        assertEquals(1f, start.anchorX, 0f)
        assertEquals(0.5f, middle.anchorX, 0.001f)
        assertEquals(0f, end.anchorX, 0.002f)
    }

    @Test fun zoomScalesIncomingLayerToFullSize() {
        val windows = listOf(window("Zoom"))
        val start = TransitionCompositorMath.presentationForInput(1, 4_000_000L, windows)
        val middle = TransitionCompositorMath.presentationForInput(1, 4_500_000L, windows)
        val end = TransitionCompositorMath.presentationForInput(1, 4_999_000L, windows)
        assertEquals(0.72f, start.scale, 0.001f)
        assertEquals(0.86f, middle.scale, 0.001f)
        assertEquals(1f, end.scale, 0.001f)
    }

    @Test fun flashUsesIncomingCrossfadeCurveDuringItsWindow() {
        val windows = listOf(window("Flash"))
        val start = TransitionCompositorMath.presentationForInput(1, 4_000_000L, windows)
        val middle = TransitionCompositorMath.presentationForInput(1, 4_500_000L, windows)
        val end = TransitionCompositorMath.presentationForInput(1, 4_999_000L, windows)

        assertEquals(0f, start.alpha, 0.001f)
        assertEquals(0.5f, middle.alpha, 0.001f)
        assertEquals(1f, end.alpha, 0.002f)
    }

    @Test fun fadeUsesIncomingAlphaWithoutChangingScaleOrPosition() {
        val presentation = TransitionCompositorMath.presentationForInput(1, 4_500_000L, listOf(window("Fade")))

        assertEquals(0.5f, presentation.alpha, 0.001f)
        assertEquals(1f, presentation.scale, 0.001f)
        assertEquals(0f, presentation.anchorX, 0.001f)
        assertEquals(0f, presentation.anchorY, 0.001f)
    }

    @Test fun incomingLayerIsHiddenOutsideTransitionWindow() {
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 3_999_000L, listOf(window())), 0f)
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 5_000_000L, listOf(window())), 0f)
    }

    @Test fun independentVideoOverlayInputsRemainVisible() {
        assertEquals(1f, TransitionCompositorMath.alphaForInput(2, 4_500_000L, listOf(window())), 0f)
    }

    @Test fun firstVideoOverlayRemainsVisibleWhenNoTransitionOverlayExists() {
        assertEquals(1f, TransitionCompositorMath.alphaForInput(1, 0L, emptyList(), false), 0f)
    }
}
