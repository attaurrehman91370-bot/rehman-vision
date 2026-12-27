package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportCancellationGuardTest {
    @Test fun exportMayPublishUntilCancelled() {
        val guard = ExportCancellationGuard()
        assertFalse(guard.isCancelled())
        assertTrue(guard.mayPublish())
    }

    @Test fun cancellationPermanentlyBlocksPublishing() {
        val guard = ExportCancellationGuard()
        guard.cancel()
        assertTrue(guard.isCancelled())
        assertFalse(guard.mayPublish())
        assertFalse(guard.tryBeginPublish())
        guard.cancel()
        assertFalse(guard.mayPublish())
    }

    @Test fun verifiedOutputPublicationIsReservedAtomically() {
        val guard = ExportCancellationGuard()
        assertTrue(guard.tryBeginPublish())
        guard.cancel()
        assertFalse(guard.isCancelled())
        assertFalse(guard.mayPublish())
        assertFalse(guard.tryBeginPublish())
    }

    @Test fun cancellationWinsIfItHappensBeforePublicationReservation() {
        val guard = ExportCancellationGuard()
        guard.cancel()
        assertFalse(guard.tryBeginPublish())
        assertTrue(guard.isCancelled())
    }
}
