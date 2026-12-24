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
    /**
     * Migrate legacy URI-keyed state to one independent entry per clip occurrence.
     * Existing stable entries win; legacy data is copied only where no stable
     * value exists, then the ambiguous URI key is removed.
     */
    fun <T> migrateLegacyEntries(
        uris: List<String>,
        ids: List<String>,
        entries: Map<String, T>
    ): Map<String, T> {
        val migrated = entries.toMutableMap()
        uris.forEachIndexed { index, uri ->
            val id = ids.getOrNull(index)?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val key = key(id)
            if (!migrated.containsKey(key)) entries[uri]?.let { migrated[key] = it }
        }
        uris.distinct().forEach { migrated.remove(it) }
        return migrated
    }

}
