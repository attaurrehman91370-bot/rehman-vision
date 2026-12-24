package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectScalePolicyTest {
    @Test fun largeProjectsUseSmallerTransitionFramesAndBatches() {
        assertEquals(512, ProjectScalePolicy.transitionFrameMaxEdge(99))
        assertEquals(384, ProjectScalePolicy.transitionFrameMaxEdge(100))
        assertEquals(256, ProjectScalePolicy.transitionFrameMaxEdge(500))
        assertEquals(32, ProjectScalePolicy.analysisBatchSize(99))
        assertEquals(16, ProjectScalePolicy.analysisBatchSize(100))
        assertEquals(8, ProjectScalePolicy.analysisBatchSize(500))
    }

    @Test fun negativeAndEmptyCountsUseNormalProjectBudget() {
        assertEquals(512, ProjectScalePolicy.transitionFrameMaxEdge(0))
        assertEquals(32, ProjectScalePolicy.analysisBatchSize(-1))
    }
}
