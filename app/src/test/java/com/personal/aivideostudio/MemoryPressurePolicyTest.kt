package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryPressurePolicyTest {
    @Test fun blocksHeavyProcessingWhenAndroidReportsLowMemory() {
        assertFalse(MemoryPressurePolicy.mayStartHeavyProcessing(true, 512L * 1024L * 1024L))
    }

    @Test fun blocksHeavyProcessingBelowMinimumAvailableMemory() {
        assertFalse(MemoryPressurePolicy.mayStartHeavyProcessing(false, MemoryPressurePolicy.MIN_AVAILABLE_BYTES - 1L))
    }

    @Test fun allowsHeavyProcessingAtOrAboveMinimumAvailableMemory() {
        assertTrue(MemoryPressurePolicy.mayStartHeavyProcessing(false, MemoryPressurePolicy.MIN_AVAILABLE_BYTES))
        assertTrue(MemoryPressurePolicy.mayStartHeavyProcessing(false, 256L * 1024L * 1024L))
    }
}
