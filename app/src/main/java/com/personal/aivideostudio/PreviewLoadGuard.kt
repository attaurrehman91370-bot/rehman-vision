package com.personal.aivideostudio

/**
 * Rejects delayed media callbacks that belong to a preview request superseded
 * by a seek or clip switch.
 */
internal class PreviewLoadGuard {
    private var generation = 0L

    fun begin(): Long {
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        return generation
    }

    fun isCurrent(token: Long): Boolean = token == generation
}
