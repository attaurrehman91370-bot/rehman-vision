package com.personal.aivideostudio

/**
 * Bounded cache for project-time clip durations. Keys include the clip's
 * effective trim and speed settings so edits naturally produce fresh entries.
 */
internal class ClipDurationCache(private val capacity: Int = 512) {
    private val values = object : LinkedHashMap<String, Long>(capacity.coerceAtLeast(1), 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > capacity.coerceAtLeast(1)
    }

    @Synchronized
    fun get(key: String): Long? = values[key]

    @Synchronized
    fun put(key: String, durationMs: Long) {
        if (key.isNotBlank() && durationMs > 0L) values[key] = durationMs
    }

    @Synchronized
    fun clear() = values.clear()

    @Synchronized
    fun size(): Int = values.size
}
