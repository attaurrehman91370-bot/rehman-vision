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

    @Test fun thumbnailCacheBudgetAdaptsToDeviceAndBooster() {
        assertTrue(MemoryPressurePolicy.thumbnailCacheKilobytes(96, true, false) <= 4 * 1024)
        assertTrue(MemoryPressurePolicy.thumbnailCacheKilobytes(512, false, false) >
            MemoryPressurePolicy.thumbnailCacheKilobytes(512, false, true))
    }

    @Test fun thumbnailWorkersAreLimitedOnLowMemoryDevices() {
        assertTrue(MemoryPressurePolicy.thumbnailWorkerCount(512, true, false, 512L * 1024L * 1024L) == 1)
        assertTrue(MemoryPressurePolicy.thumbnailWorkerCount(512, false, true, 512L * 1024L * 1024L) == 1)
        assertTrue(MemoryPressurePolicy.thumbnailWorkerCount(512, false, false, 512L * 1024L * 1024L) == 2)
    }

    @Test fun thumbnailWorkersFallBackToOneWhenAvailableMemoryIsLow() {
        assertTrue(MemoryPressurePolicy.thumbnailWorkerCount(256, false, false, 64L * 1024L * 1024L) == 1)
    }
}
