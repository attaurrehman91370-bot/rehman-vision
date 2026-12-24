package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionVisualVerificationTest {
    private fun window(name: String) =
        TransitionTimelinePlanner.TransitionWindow(0, name, 4_000L, 5_000L)

    @Test
    fun allCatalogTransitionsKeepFiniteBoundedTransformsAtVisualCheckpoints() {
        val checkpoints = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        assertEquals(400, TransitionCatalog.all.size)

        TransitionCatalog.all.forEach { definition ->
            checkpoints.forEach { progress ->
                val frame = TransitionCatalog.evaluate(definition, progress)
                assertTrue("${definition.id} alpha at $progress", frame.alpha.isFinite() && frame.alpha in 0f..1f)
                assertTrue("${definition.id} scaleX at $progress", frame.scaleX.isFinite() && frame.scaleX in 0.1f..2.5f)
                assertTrue("${definition.id} scaleY at $progress", frame.scaleY.isFinite() && frame.scaleY in 0.1f..2.5f)
                assertTrue("${definition.id} anchorX at $progress", frame.anchorX.isFinite() && frame.anchorX in -1f..1f)
                assertTrue("${definition.id} anchorY at $progress", frame.anchorY.isFinite() && frame.anchorY in -1f..1f)
            }
        }
    }

    @Test
    fun everyCatalogTransitionSettlesToTheSameFullyVisibleFinalFrame() {
        TransitionCatalog.all.forEach { definition ->
            val end = TransitionCatalog.evaluate(definition, 1f)
            assertEquals("${definition.id} final alpha", 1f, end.alpha, 0.0001f)
            assertEquals("${definition.id} final scaleX", 1f, end.scaleX, 0.0001f)
            assertEquals("${definition.id} final scaleY", 1f, end.scaleY, 0.0001f)
            assertEquals("${definition.id} final anchorX", 0f, end.anchorX, 0.0001f)
            assertEquals("${definition.id} final anchorY", 0f, end.anchorY, 0.0001f)
        }
    }

    @Test
    fun outgoingLayerRemainsOpaqueAtEveryTransitionCheckpoint() {
        val checkpointsUs = listOf(4_000_000L, 4_250_000L, 4_500_000L, 4_750_000L, 4_999_000L)
        TransitionCatalog.all.forEach { definition ->
            checkpointsUs.forEach { timeUs ->
                assertEquals(
                    "${definition.id} outgoing frame at $timeUs",
                    1f,
                    TransitionCompositorMath.alphaForInput(0, timeUs, listOf(window(definition.name))),
                    0f
                )
            }
        }
    }

    @Test
    fun previewTransformMatchesCatalogAtIntermediateProgressForEveryTransition() {
        TransitionCatalog.all.forEach { definition ->
            val expected = TransitionCatalog.evaluate(definition, 0.37f)
            val actual = TransitionCompositorMath.presentationForInput(
                1,
                4_370_000L,
                listOf(window(definition.name))
            )
            assertEquals("${definition.id} alpha", expected.alpha, actual.alpha, 0.0001f)
            assertEquals("${definition.id} scaleX", expected.scaleX, actual.scaleX, 0.0001f)
            assertEquals("${definition.id} scaleY", expected.scaleY, actual.scaleY, 0.0001f)
            assertEquals("${definition.id} anchorX", expected.anchorX, actual.anchorX, 0.0001f)
            assertEquals("${definition.id} anchorY", expected.anchorY, actual.anchorY, 0.0001f)
        }
    }

    @Test
    fun flashOverlayRisesToAPeakAndReturnsToZeroWithoutNegativeAlpha() {
        assertEquals(0f, TransitionFlashOverlayPolicy.alpha(0f), 0f)
        assertEquals(0.9f, TransitionFlashOverlayPolicy.alpha(0.5f), 0.0001f)
        assertEquals(0f, TransitionFlashOverlayPolicy.alpha(1f), 0f)
        listOf(Float.NaN, Float.NEGATIVE_INFINITY, -1f, 0f, 0.25f, 0.5f, 0.75f, 1f, 2f)
            .forEach { progress ->
                val alpha = TransitionFlashOverlayPolicy.alpha(progress)
                assertTrue("flash alpha for $progress", alpha.isFinite() && alpha in 0f..0.9f)
            }
    }

    @Test
    fun frameCheckpointsStayInsideRenderedDurationAndIncludeTransitionBoundaries() {
        val samples = TransitionFrameSamplePolicy.sampleTimesMs(
            videoDurationMs = 60_000L,
            transitionBoundarySampleTimesMs = listOf(4_000L, 29_500L, 59_999L, 80_000L)
        )
        assertTrue(samples.containsAll(listOf(0L, 4_000L, 29_500L, 30_000L, 59_900L, 59_999L)))
        assertTrue(samples.all { it >= 0L && it < 60_000L })
        assertEquals(samples.distinct().sorted(), samples)
    }

    @Test
    fun android12And13StaySequentialWhileAndroid14PlusUsesOverlapPolicy() {
        listOf(31, 32, 33).forEach { sdk ->
            assertTrue(TransitionPreviewPlatformPolicy.usesSequentialFallback(sdk))
            assertTrue(!TransitionPreviewPlatformPolicy.supportsOverlapPreview(sdk))
        }
        listOf(34, 35, 36).forEach { sdk ->
            assertTrue(TransitionPreviewPlatformPolicy.supportsOverlapPreview(sdk))
            assertTrue(!TransitionPreviewPlatformPolicy.usesSequentialFallback(sdk))
        }
    }
}
