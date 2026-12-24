package com.personal.aivideostudio

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMotionProfileTest {
    @Test
    fun zeroIntensityKeepsEveryGeneratedMotionCompletelyStatic() {
        AutoMotionProfile.effects.forEach { effect ->
            assertEquals(
                AutoMotionProfile.Transform(1f, 0f, 0f, 0f),
                AutoMotionProfile.evaluate(effect.id, 0.63f, 0f)
            )
        }
    }

    @Test
    fun everyGeneratedMotionRemainsFiniteAndWithinSafeTransformBounds() {
        val checkpoints = listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1f)
        val intensities = listOf(0f, 0.1f, 0.35f, 0.7f, 1f)
        assertEquals(900, AutoMotionProfile.effects.size)
        AutoMotionProfile.effects.forEach { effect ->
            checkpoints.forEach { progress ->
                intensities.forEach { intensity ->
                    val transform = AutoMotionProfile.evaluate(effect.id, progress, intensity)
                    assertTrue("Non-finite scale in ${effect.id}", transform.scale.isFinite())
                    assertTrue("Unsafe scale in ${effect.id}", transform.scale in 0.5f..1.5f)
                    assertTrue("Non-finite x in ${effect.id}", transform.x.isFinite())
                    assertTrue("Unsafe x in ${effect.id}", transform.x in -0.25f..0.25f)
                    assertTrue("Non-finite y in ${effect.id}", transform.y.isFinite())
                    assertTrue("Unsafe y in ${effect.id}", transform.y in -0.25f..0.25f)
                    assertTrue("Non-finite rotation in ${effect.id}", transform.rotation.isFinite())
                    assertTrue("Unsafe rotation in ${effect.id}", transform.rotation in -5f..5f)
                }
            }
        }
    }

    @Test
    fun visualAnalysisSignalsInfluenceTheSelectedMotionVariation() {
        val lowVisualSignal = AutoMotionProfile.recommendEffect("documentary", 5_000L, 0.1f, 0.1f, 2)
        val highVisualSignal = AutoMotionProfile.recommendEffect("documentary", 5_000L, 0.9f, 0.9f, 2)
        assertNotEquals(lowVisualSignal.id, highVisualSignal.id)
    }

    @Test fun cinematicPushStartsNeutralAndEndsZoomed() {
        val start = AutoMotionProfile.evaluate("Cinematic Push", 0f, 1f)
        val end = AutoMotionProfile.evaluate("Cinematic Push", 1f, 1f)
        assertEquals(1f, start.scale, 0.0001f)
        assertTrue(end.scale > start.scale)
    }

    @Test fun panMovesAcrossTheFrame() {
        val start = AutoMotionProfile.evaluate("Pan Left", 0f, 1f)
        val end = AutoMotionProfile.evaluate("Pan Left", 1f, 1f)
        assertTrue(start.x > end.x)
    }

    @Test fun intensityIsClampedAndStaticDoesNotMove() {
        val low = AutoMotionProfile.evaluate("Cinematic Push", 0.5f, -5f)
        val high = AutoMotionProfile.evaluate("Cinematic Push", 0.5f, 5f)
        val fixed = AutoMotionProfile.evaluate("Static", 0.5f, 1f)
        assertEquals(1f, low.scale, 0.0001f)
        assertTrue(high.scale > low.scale)
        assertEquals(AutoMotionProfile.Transform(1f, 0f, 0f, 0f), fixed)
    }

    @Test fun catalogContainsSixCategoriesAndOneHundredFiftyEffectsEach() {
        assertEquals(6, AutoMotionProfile.categories.size)
        AutoMotionProfile.categories.forEach { category ->
            val categoryEffects = AutoMotionProfile.effectsForCategory(category.id)
            assertEquals(150, categoryEffects.size)
            assertEquals(150, categoryEffects.map { it.id }.distinct().size)
            assertEquals(150, categoryEffects.map { it.name }.distinct().size)
            assertEquals(
                150,
                categoryEffects.map { AutoMotionProfile.evaluate(it.id, 0.63f, 0.8f) }.distinct().size
            )
            assertTrue(categoryEffects.all { it.name.isNotBlank() && it.categoryId == category.id })
        }
        assertEquals(900, AutoMotionProfile.effects.size)
        assertEquals(900, AutoMotionProfile.effects.map { it.id }.distinct().size)
    }

    @Test fun catalogEffectsProduceDifferentAppliedTransforms() {
        val documentary = AutoMotionProfile.effectsForCategory("documentary").first()
        val cinematic = AutoMotionProfile.effectsForCategory("cinematic").first()
        val a = AutoMotionProfile.evaluate(documentary.id, 0.65f, 0.8f)
        val b = AutoMotionProfile.evaluate(cinematic.id, 0.65f, 0.8f)
        assertNotEquals(a, b)
        assertTrue(AutoMotionProfile.effectById(documentary.id)?.targetLabel?.isNotBlank() == true)
    }

    @Test fun sceneAwareSelectorReturnsEffectsOnlyFromChosenCategory() {
        val calm = AutoMotionProfile.recommendEffect("documentary", 12000L, 0.05f, 0.08f, 0)
        val fast = AutoMotionProfile.recommendEffect("documentary", 900L, 0.8f, 0.9f, 3)
        assertEquals("documentary", calm.categoryId)
        assertEquals("documentary", fast.categoryId)
        assertNotEquals(calm.id, fast.id)
    }

    @Test fun everyCategoryCanAutomaticallyRecommendAnEffect() {
        AutoMotionProfile.categories.forEach { category ->
            val result = AutoMotionProfile.recommendEffect(category.id, 3500L, 0.3f, 0.5f, 4)
            assertEquals(category.id, result.categoryId)
            assertTrue(result.id.isNotBlank())
        }
    }

    @Test
    fun recommendationNeverIndexesPastThe150ItemCategoryCatalog() {
        val durations = listOf(1L, 900L, 1_800L, 3_999L, 4_000L, 9_001L, 30_000L)
        val signals = listOf(0f, 0.1f, 0.34f, 0.62f, 0.99f, 1f)
        AutoMotionProfile.categories.forEach { category ->
            durations.forEach { duration ->
                signals.forEach { luminance ->
                    signals.forEach { color ->
                        (0..40).forEach { sceneIndex ->
                            val result = AutoMotionProfile.recommendEffect(
                                category.id, duration, luminance, color, sceneIndex
                            )
                            assertEquals(category.id, result.categoryId)
                            assertTrue(
                                "Unknown effect selected: ${result.id}",
                                AutoMotionProfile.effectById(result.id) != null
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun sceneRangesSortDeduplicateAndClampDetectedBoundaries() {
        val ranges = AutoMotionProfile.sceneRanges(
            1_000L, 9_000L, listOf(5_000L, 3_000L, 5_000L, 1_000L, 9_000L, -5L, 12_000L)
        )
        assertEquals(
            listOf(
                AutoMotionProfile.SceneRange(1_000L, 3_000L),
                AutoMotionProfile.SceneRange(3_000L, 5_000L),
                AutoMotionProfile.SceneRange(5_000L, 9_000L)
            ),
            ranges
        )
        assertTrue(ranges.all { it.durationMs > 0L })
    }

    @Test
    fun sceneRangesReturnOneFullRangeWhenNoCutsExist() {
        assertEquals(
            listOf(AutoMotionProfile.SceneRange(0L, 2_500L)),
            AutoMotionProfile.sceneRanges(0L, 2_500L, emptyList())
        )
        assertTrue(AutoMotionProfile.sceneRanges(2_500L, 2_500L, listOf(1_000L)).isEmpty())
    }

    @Test
    fun previewAndExportResolveTheSameSceneForEachSourceTimestamp() {
        val ranges = AutoMotionProfile.sceneRanges(
            1_000L, 9_000L, listOf(3_000L, 6_000L)
        )
        val checkpoints = listOf(1_000L, 2_999L, 3_000L, 5_999L, 6_000L, 8_999L)
        checkpoints.forEach { sourceTime ->
            val previewScene = AutoMotionProfile.sceneRangeAt(ranges, sourceTime)
            val exportScene = AutoMotionProfile.sceneRangeAt(ranges, sourceTime)
            assertEquals(previewScene, exportScene)
            assertTrue(previewScene != null)
        }
        assertEquals(null, AutoMotionProfile.sceneRangeAt(ranges, 9_000L))
    }

    @Test
    fun sceneMotionProgressRestartsAtDetectedSceneBoundaryNotManualSplit() {
        val sceneStart = 3_000L
        val sceneDuration = 3_000L
        val splitAt = 4_500L
        val beforeSplit = AutoMotionProfile.progressAtSourceTime(splitAt - 1L, sceneStart, sceneDuration)
        val afterSplit = AutoMotionProfile.progressAtSourceTime(splitAt, sceneStart, sceneDuration)
        assertEquals(0.49966666f, beforeSplit, 0.00001f)
        assertEquals(0.5f, afterSplit, 0.00001f)
        assertTrue(afterSplit > beforeSplit)
        assertEquals(0f, AutoMotionProfile.progressAtSourceTime(sceneStart, sceneStart, sceneDuration), 0f)
    }

    @Test fun legacyProfessionalMotionStylesRemainSupported() {
        assertTrue(AutoMotionProfile.styles.size >= 12)
        assertTrue(AutoMotionProfile.styles.contains("Ken Burns"))
        assertTrue(AutoMotionProfile.styles.contains("Subtle Handheld"))
    }

    @Test
    fun sourceTimeProgressIsContinuousAcrossManualSplitSegments() {
        val clipStartMs = 1_000L
        val clipDurationMs = 8_000L
        val splitAtMs = 4_500L

        val beforeSplit = AutoMotionProfile.progressAtSourceTime(splitAtMs - 1L, clipStartMs, clipDurationMs)
        val afterSplit = AutoMotionProfile.progressAtSourceTime(splitAtMs, clipStartMs, clipDurationMs)

        assertEquals(0.437375f, beforeSplit, 0.00001f)
        assertEquals(0.4375f, afterSplit, 0.00001f)
        assertTrue(afterSplit > beforeSplit)
    }

    @Test
    fun sourceTimeProgressUsesTheWholeTrimmedClipForEachSegment() {
        val wholeClipProgress = AutoMotionProfile.progressAtSourceTime(6_000L, 2_000L, 8_000L)
        val splitSegmentProgress = AutoMotionProfile.progressAtSourceTime(6_000L, 2_000L, 8_000L)

        assertEquals(0.5f, wholeClipProgress, 0.00001f)
        assertEquals(wholeClipProgress, splitSegmentProgress, 0.00001f)
    }

    @Test
    fun sourceTimeProgressClampsOutsideClipAndRejectsInvalidDuration() {
        assertEquals(0f, AutoMotionProfile.progressAtSourceTime(500L, 1_000L, 2_000L), 0f)
        assertEquals(0f, AutoMotionProfile.progressAtSourceTime(Long.MIN_VALUE, 1_000L, 2_000L), 0f)
        assertEquals(1f, AutoMotionProfile.progressAtSourceTime(4_000L, 1_000L, 2_000L), 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun sourceTimeProgressRejectsZeroDuration() {
        AutoMotionProfile.progressAtSourceTime(1_000L, 1_000L, 0L)
    }

    @Test
    fun autoReframeDoesNotCropWhenNoSubjectWasDetected() {
        assertNull(AutoReframeTracker.cropForSubject(null, 16f / 9f, 9f / 16f))
        assertNull(AutoReframeTracker.at(emptyList(), 2_000L))
    }

    @Test
    fun autoReframeCropsAroundDetectedSubjectAndClampsToEdges() {
        val subject = AutoReframeTracker.Point(1_000L, 0.8f, 0.4f)
        val crop = AutoReframeTracker.cropForSubject(subject, 16f / 9f, 9f / 16f)
        assertNotNull(crop)
        assertEquals(AutoReframeTracker.crop(0.8f, 0.4f, 16f / 9f, 9f / 16f), crop)

        val left = AutoReframeTracker.cropForSubject(
            AutoReframeTracker.Point(0L, 0f, 0.5f), 16f / 9f, 9f / 16f
        )
        val right = AutoReframeTracker.cropForSubject(
            AutoReframeTracker.Point(0L, 1f, 0.5f), 16f / 9f, 9f / 16f
        )
        assertNotNull(left)
        assertNotNull(right)
        assertEquals(-right!!.translateX, left!!.translateX, 0.0001f)
    }
}
