package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMotionVisualClassifierTest {
    @Test fun natureImageSelectsNatureMotionAndAnimation() {
        val labels = listOf(
            AutoMotionVisualClassifier.Label("forest", 0.91f),
            AutoMotionVisualClassifier.Label("tree", 0.84f),
            AutoMotionVisualClassifier.Label("river", 0.72f)
        )
        val result = AutoMotionVisualClassifier.recommend(labels)
        assertEquals("nature", result.categoryId)
        assertEquals("Nature", AutoMotionVisualClassifier.recommendAnimationCategory(labels))
        assertTrue(result.evidence.isNotEmpty())
    }

    @Test fun sportsImageSelectsActionMotion() {
        val result = AutoMotionVisualClassifier.recommend(
            listOf(AutoMotionVisualClassifier.Label("sports", 0.88f), AutoMotionVisualClassifier.Label("ball", 0.75f))
        )
        assertEquals("action", result.categoryId)
    }

    @Test fun islamicVisualSelectsIslamicAnimationCategory() {
        assertEquals(
            "Islamic",
            AutoMotionVisualClassifier.recommendAnimationCategory(
                listOf(AutoMotionVisualClassifier.Label("mosque", 0.93f))
            )
        )
    }

    @Test fun unknownLabelsUseSafeDocumentaryFallback() {
        val result = AutoMotionVisualClassifier.recommend(
            listOf(AutoMotionVisualClassifier.Label("unknown object", 0.99f))
        )
        assertEquals("documentary", result.categoryId)
        assertEquals(0f, result.confidence, 0f)
    }

    @Test fun weakAndInvalidScoresAreIgnored() {
        val result = AutoMotionVisualClassifier.recommend(
            listOf(AutoMotionVisualClassifier.Label("forest", 0.1f), AutoMotionVisualClassifier.Label("tree", Float.NaN))
        )
        assertEquals("documentary", result.categoryId)
    }
}
