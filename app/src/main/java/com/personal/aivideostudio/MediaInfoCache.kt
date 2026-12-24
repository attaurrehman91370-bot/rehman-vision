package com.personal.aivideostudio

import java.util.concurrent.ConcurrentHashMap

/**
 * Small thread-safe cache for expensive, stable media lookups (MIME type, duration).
 *
 * Results are stored only when [shouldCache] accepts them, so a transient failure that
 * returned a fallback value is looked up again next time instead of being remembered.
 * The cache is bounded: when [maxEntries] is exceeded it is cleared, which keeps memory
 * use predictable without LRU bookkeeping on the UI thread.
 */
class MediaInfoCache<V : Any>(private val maxEntries: Int = 256) {
    private val entries = ConcurrentHashMap<String, V>()

    init {
        require(maxEntries > 0) { "maxEntries must be positive." }
    }

    val size: Int get() = entries.size

    fun getOrCompute(key: String, shouldCache: (V) -> Boolean = { true }, compute: () -> V): V {
        entries[key]?.let { return it }
        val value = compute()
        if (shouldCache(value)) {
            if (entries.size >= maxEntries) entries.clear()
            entries[key] = value
        }
        return value
    }

    fun clear() = entries.clear()
}
