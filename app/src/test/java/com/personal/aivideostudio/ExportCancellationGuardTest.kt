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

    @Test fun concurrentCancelAndPublishHaveExactlyOneWinner() {
        repeat(100) {
            val guard = ExportCancellationGuard()
            val start = java.util.concurrent.CountDownLatch(1)
            val finished = java.util.concurrent.CountDownLatch(2)
            val publicationWon = java.util.concurrent.atomic.AtomicBoolean(false)

            Thread {
                start.await()
                guard.cancel()
                finished.countDown()
            }.start()
            Thread {
                start.await()
                publicationWon.set(guard.tryBeginPublish())
                finished.countDown()
            }.start()

            start.countDown()
            finished.await()
            if (publicationWon.get()) {
                assertFalse(guard.isCancelled())
            } else {
                assertTrue(guard.isCancelled())
            }
        }
    }

    @Test fun cancellationWinsIfItHappensBeforePublicationReservation() {
        val guard = ExportCancellationGuard()
        guard.cancel()
        assertFalse(guard.tryBeginPublish())
        assertTrue(guard.isCancelled())
    }
}
