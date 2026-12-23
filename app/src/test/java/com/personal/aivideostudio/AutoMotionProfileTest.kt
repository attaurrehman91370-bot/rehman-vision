package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMotionProfileTest {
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

    @Test fun legacyProfessionalMotionStylesRemainSupported() {
        assertTrue(AutoMotionProfile.styles.size >= 12)
        assertTrue(AutoMotionProfile.styles.contains("Ken Burns"))
        assertTrue(AutoMotionProfile.styles.contains("Subtle Handheld"))
    }
}
