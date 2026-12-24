package com.personal.aivideostudio

import java.util.UUID

/**
 * Stable identity helpers for timeline clip instances.
 *
 * A URI identifies source media, not a timeline occurrence. The same URI may
 * appear multiple times in one project, with independent trim and split state.
 */
internal object ClipInstanceIdentity {
    fun newId(): String = UUID.randomUUID().toString()

    fun key(id: String): String = "clip:$id"

    /**
     * Re-associate IDs with restored media by URI occurrence, not by URI map.
     * Repeated URIs consume IDs in their original order; new occurrences get
     * fresh IDs and cannot inherit another occurrence's state accidentally.
     */
    fun restoreIds(
        savedUris: List<String>,
        savedIds: List<String>,
        incomingUris: List<String>,
        newId: () -> String = ::newId
    ): List<String> {
        val idsByUri = mutableMapOf<String, java.util.ArrayDeque<String>>()
        val usedIds = mutableSetOf<String>()
        savedUris.forEachIndexed { index, uri ->
            val id = savedIds.getOrNull(index)?.takeIf { it.isNotBlank() }
            if (id != null && usedIds.add(id)) idsByUri.getOrPut(uri) { java.util.ArrayDeque() }.addLast(id)
        }
        return incomingUris.map { uri ->
            idsByUri[uri]?.pollFirst() ?: newId()
        }
    }
}
