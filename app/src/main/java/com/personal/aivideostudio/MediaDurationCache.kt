package com.personal.aivideostudio

/**
 * Small access-ordered cache for media metadata that is expensive to retrieve.
 * The bounded size prevents long editing sessions from retaining every URI.
 */
internal class MediaDurationCache(private val capacity: Int = 256) {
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
