package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeavyProcessingPolicyTest {
    @Test
    fun allowsWorkOnlyWhenNoHeavyOperationIsRunning() {
        assertTrue(HeavyProcessingPolicy.mayStartAnotherOperation(false, false, false, false))
        assertFalse(HeavyProcessingPolicy.mayStartAnotherOperation(true, false, false, false))
        assertFalse(HeavyProcessingPolicy.mayStartAnotherOperation(false, true, false, false))
        assertFalse(HeavyProcessingPolicy.mayStartAnotherOperation(false, false, true, false))
        assertFalse(HeavyProcessingPolicy.mayStartAnotherOperation(false, false, false, true))
    }
    @Test
    fun blocksRepeatedAndCrossFeatureHeavyOperations() {
        assertFalse(HeavyProcessingPolicy.mayStartAnotherOperation(false, false, false, false, false, false, true))
        assertFalse(HeavyProcessingPolicy.mayStartAnotherOperation(false, false, false, false, false, false, false, true))
        assertTrue(HeavyProcessingPolicy.mayStartAnotherOperation(false, false, false, false, false, false, false, false))
    }

}
