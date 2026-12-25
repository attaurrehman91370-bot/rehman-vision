package com.personal.aivideostudio

/**
 * Caches the first matching media index until the owning media list changes.
 * The owner must call invalidate whenever it replaces or reorders that list.
 */
internal class FirstVideoIndexCache {
    private var cached = false
    private var cachedIndex = -1

    fun <T> find(items: List<T>, isVideo: (T) -> Boolean): Int {
        if (cached) return cachedIndex
        cachedIndex = items.indexOfFirst(isVideo)
        cached = true
        return cachedIndex
    }

    fun invalidate() {
        cached = false
        cachedIndex = -1
    }
}
