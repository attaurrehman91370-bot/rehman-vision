package com.personal.aivideostudio

/** Conservative gate for optional memory-heavy analysis and image processing. */
internal object MemoryPressurePolicy {
    const val MIN_AVAILABLE_BYTES = 96L * 1024L * 1024L

    fun mayStartHeavyProcessing(lowMemory: Boolean, availableBytes: Long): Boolean =
        !lowMemory && availableBytes >= MIN_AVAILABLE_BYTES

    fun thumbnailCacheKilobytes(memoryClassMb: Int, lowRamDevice: Boolean, boosterEnabled: Boolean): Int {
        val baseMb = when {
            lowRamDevice || memoryClassMb <= 128 -> 4
            memoryClassMb <= 256 -> 6
            else -> 10
        }
        val adjustedMb = if (boosterEnabled) (baseMb / 2).coerceAtLeast(2) else baseMb
        return adjustedMb * 1024
    }

    fun thumbnailWorkerCount(
        memoryClassMb: Int,
        lowRamDevice: Boolean,
        lowMemory: Boolean,
        availableBytes: Long
    ): Int = if (
        lowRamDevice || memoryClassMb <= 128 || lowMemory ||
        availableBytes < 128L * 1024L * 1024L
    ) 1 else 2
}
