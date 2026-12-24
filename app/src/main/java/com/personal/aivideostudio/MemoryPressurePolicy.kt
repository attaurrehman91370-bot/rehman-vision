package com.personal.aivideostudio

/** Conservative gate for optional memory-heavy analysis and image processing. */
internal object MemoryPressurePolicy {
    const val MIN_AVAILABLE_BYTES = 96L * 1024L * 1024L

    fun mayStartHeavyProcessing(lowMemory: Boolean, availableBytes: Long): Boolean =
        !lowMemory && availableBytes >= MIN_AVAILABLE_BYTES
}
