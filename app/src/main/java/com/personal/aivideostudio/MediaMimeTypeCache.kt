package com.personal.aivideostudio

/**
 * Bounded access-ordered cache for provider MIME lookups used throughout the editor.
 */
internal class MediaMimeTypeCache(private val capacity: Int = 256) {
    private val values = object : LinkedHashMap<String, String>(capacity.coerceAtLeast(1), 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > capacity.coerceAtLeast(1)
    }

    @Synchronized
    fun get(key: String): String? = values[key]

    @Synchronized
    fun put(key: String, mimeType: String) {
        if (key.isNotBlank() && mimeType.isNotBlank()) values[key] = mimeType
    }

    @Synchronized
    fun clear() = values.clear()

    @Synchronized
    fun size(): Int = values.size
}
