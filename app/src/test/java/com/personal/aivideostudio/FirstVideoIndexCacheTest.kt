package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstVideoIndexCacheTest {
    @Test
    fun findsFirstVideoAndReusesCachedResult() {
        val cache = FirstVideoIndexCache()
        val items = listOf("image", "video", "video")
        var scans = 0
        val predicate: (Any?) -> Boolean = { scans++; it == "video" }

        assertEquals(1, cache.find(items, predicate))
        assertEquals(1, cache.find(items, predicate))
        assertEquals(2, scans)
    }

    @Test
    fun invalidationRecomputesAfterMediaOrderChanges() {
        val cache = FirstVideoIndexCache()
        val first = listOf("image", "video")
        val reordered = listOf("video", "image")

        assertEquals(1, cache.find(first) { it == "video" })
        cache.invalidate()
        assertEquals(0, cache.find(reordered) { it == "video" })
    }

    @Test
    fun returnsMinusOneWhenNoVideoExists() {
        val cache = FirstVideoIndexCache()
        assertEquals(-1, cache.find(listOf("image", "image")) { it == "video" })
    }
}
