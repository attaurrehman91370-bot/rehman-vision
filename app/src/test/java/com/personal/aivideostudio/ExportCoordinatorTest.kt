package com.personal.aivideostudio

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class ExportCoordinatorTest {
    @Test fun notificationCancellationMarksTheActiveExportGuardCancelled() {
        val guard = ExportCancellationGuard()
        try {
            ExportCoordinator.cancellationGuard = guard
            ExportCoordinator.cancelCurrentExport()
            assertTrue(guard.isCancelled())
        } finally {
            ExportCoordinator.cancellationGuard = null
            ExportCoordinator.transformer = null
        }
    }
}
