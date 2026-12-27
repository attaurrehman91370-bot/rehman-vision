package com.personal.aivideostudio

import java.util.concurrent.atomic.AtomicInteger

/** Coordinates export cancellation with the final verified-output publication boundary.
 * Kept in the main source set so both the activity and local JVM tests share one state machine.
 */
internal class ExportCancellationGuard {
    private val state = AtomicInteger(STATE_ACTIVE)

    fun cancel() {
        state.compareAndSet(STATE_ACTIVE, STATE_CANCELLED)
    }

    fun isCancelled(): Boolean = state.get() == STATE_CANCELLED

    fun mayPublish(): Boolean = state.get() == STATE_ACTIVE

    /** Atomically reserves publication so a late cancel cannot race a verified output. */
    fun tryBeginPublish(): Boolean = state.compareAndSet(STATE_ACTIVE, STATE_PUBLISHING)

    private companion object {
        const val STATE_ACTIVE = 0
        const val STATE_CANCELLED = 1
        const val STATE_PUBLISHING = 2
    }
}
