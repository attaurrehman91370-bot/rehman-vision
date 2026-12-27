package com.personal.aivideostudio

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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

    @Test fun concurrentCancellationAndPublicationNeverBothWin() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            repeat(500) {
                val guard = ExportCancellationGuard()
                val start = CountDownLatch(1)
                val cancel = executor.submit<Boolean> {
                    assertTrue(start.await(5, TimeUnit.SECONDS))
                    guard.cancel()
                    guard.isCancelled()
                }
                val publish = executor.submit<Boolean> {
                    assertTrue(start.await(5, TimeUnit.SECONDS))
                    guard.tryBeginPublish()
                }
                start.countDown()

                val cancellationWon = cancel.get(5, TimeUnit.SECONDS)
                val publicationWon = publish.get(5, TimeUnit.SECONDS)
                assertFalse(
                    "Cancellation and publication both won in iteration $it",
                    cancellationWon && publicationWon
                )
                assertTrue(
                    "Neither cancellation nor publication reserved the state in iteration $it",
                    cancellationWon || publicationWon
                )
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
