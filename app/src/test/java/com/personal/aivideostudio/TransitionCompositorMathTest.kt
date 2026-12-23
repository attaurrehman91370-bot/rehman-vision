package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionCompositorMathTest {
    private fun window(name: String = "Fade") =
        TransitionTimelinePlanner.TransitionWindow(0, name, 4_000L, 5_000L)

    @Test fun mainLayerRemainsVisibleAndIncomingLayerUsesCatalogAlpha() {
        val windows = listOf(window())
        val expected = TransitionCatalog.evaluate(TransitionCatalog.find("Fade")!!, 0.5f)
        assertEquals(1f, TransitionCompositorMath.alphaForInput(0, 4_500_000L, windows), 0f)
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 3_999_000L, windows), 0f)
        assertEquals(expected.alpha, TransitionCompositorMath.alphaForInput(1, 4_500_000L, windows), 0.0001f)
        assertEquals(0f, TransitionCompositorMath.alphaForInput(1, 5_000_000L, windows), 0f)
    }

    @Test fun slideProfilesMoveIncomingLayerTowardCenter() {
        val windows = listOf(window("Slide"))
        val start = TransitionCompositorMath.presentationForInput(1, 4_000_000L, windows)
        val middle = TransitionCompositorMath.presentationForInput(1, 4_500_000L, windows)
        val end = TransitionCompositorMath.presentationForInput(1, 4_999_000L, windows)
        assertTrue(start.anchorX > middle.anchorX)
        assertTrue(middle.anchorX > end.anchorX)
        assertEquals(0f, end.anchorX, 0.002f)
    }

    @Test fun zoomProfilesScaleIncomingLayerToFullSize() {
        val windows = listOf(window("Zoom"))
        val start = TransitionCompositorMath.presentationForInput(1, 4_000_000L, windows)
        val middle = TransitionCompositorMath.presentationForInput(1, 4_500_000L, windows)
        val end = TransitionCompositorMath.presentationForInput(1, 4_999_000L, windows)
        assertTrue(start.scale < middle.scale)
        assertTrue(middle.scale < end.scale)
        assertEquals(1f, end.scale, 0.002f)
    }

    @Test fun flashProfileHasIndependentAlphaCurve() {
        val windows = listOf(window("Flash"))
        val start = TransitionCompositorMath.presentationForInput(1, 4_000_000L, windows)
        val middle = TransitionCompositorMath.presentationForInput(1, 4_500_000L, windows)
        val end = TransitionCompositorMath.presentationForInput(1, 4_999_000L, windows)
        assertEquals(0f, start.alpha, 0.001f)
        assertTrue(middle.alpha > 0f)
        assertEquals(1f, end.alpha, 0.002f)
    }

    @Test fun catalogTransformIsSharedWithExportMath() {
        val definition = TransitionCatalog.find("Push Left")!!
        val progress = 0.43f
        val expected = TransitionCatalog.evaluate(definition, progress)
        val actual = TransitionCompositorMath.presentationForInput(
            1, 4_430_000L, listOf(window(definition.name))
        )
        assertEquals(expected.alpha, actual.alpha, 0.0001f)
        assertEquals(expected.scaleX, actual.scaleX, 0.0001f)
        assertEquals(expected.scaleY, actual.scaleY, 0.0001f)
        assertEquals(expected.anchorX, actual.anchorX, 0.0001f)
        assertEquals(expected.anchorY, actual.anchorY, 0.0001f)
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
