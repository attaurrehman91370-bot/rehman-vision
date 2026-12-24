package com.personal.aivideostudio

import java.util.concurrent.atomic.AtomicBoolean

/** Prevents a cancelled export callback from publishing a partial output. */
internal class ExportCancellationGuard {
    private val cancelled = AtomicBoolean(false)

    fun cancel() {
        cancelled.set(true)
    }

    fun isCancelled(): Boolean = cancelled.get()

    fun mayPublish(): Boolean = !cancelled.get()
}
