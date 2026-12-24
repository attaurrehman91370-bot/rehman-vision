package com.personal.aivideostudio

/**
 * Stable key and duration rules for independently configurable transition boundaries.
 */
internal object TransitionBoundarySettings {
    fun clipKey(outgoingClipIndex: Int): String {
        require(outgoingClipIndex >= 0) { "Clip boundary index must be non-negative" }
        return outgoingClipIndex.toString()
    }

    fun splitKey(clipIndex: Int, splitSourceTimeMs: Long): String {
        require(clipIndex >= 0) { "Clip index must be non-negative" }
        require(splitSourceTimeMs >= 0L) { "Split time must be non-negative" }
        return "segment:$clipIndex:$splitSourceTimeMs"
    }

    fun durationSettingKey(boundaryKey: String): String {
        require(boundaryKey.isNotBlank()) { "Boundary key must not be blank" }
        return "edit.auto_transition_duration.$boundaryKey"
    }

    fun isManualOverride(source: String?): Boolean = source == "manual"

    fun shouldRegenerateBoundary(source: String?): Boolean = !isManualOverride(source)

    fun regeneratedDurationMs(boundaryOverrideMs: Long?, currentDefaultDurationMs: Long): Long =
        resolveDurationMs(boundaryOverrideMs, null, currentDefaultDurationMs)

    fun resolveDurationMs(
        boundaryOverrideMs: Long?,
        storedDurationMs: Long?,
        defaultDurationMs: Long
    ): Long = (boundaryOverrideMs ?: storedDurationMs ?: defaultDurationMs).coerceIn(50L, 3000L)
}
