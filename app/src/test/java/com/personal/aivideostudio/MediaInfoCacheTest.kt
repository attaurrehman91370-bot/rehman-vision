package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaInfoCacheTest {
    @Test
    fun computesOnceForRepeatedLookups() {
        val cache = MediaInfoCache<Long>()
        var calls = 0
        repeat(5) { cache.getOrCompute("a") { calls++; 42L } }
        assertEquals(1, calls)
    }

    @Test
    fun rejectedValuesAreRecomputed() {
        val cache = MediaInfoCache<Long>()
        var calls = 0
        repeat(3) { cache.getOrCompute("a", shouldCache = { false }) { calls++; 5000L } }
        assertEquals(3, calls)
        assertEquals(0, cache.size)
    }

    @Test
    fun differentKeysAreIndependent() {
        val cache = MediaInfoCache<String>()
        assertEquals("x", cache.getOrCompute("1") { "x" })
        assertEquals("y", cache.getOrCompute("2") { "y" })
        assertEquals("x", cache.getOrCompute("1") { "changed" })
    }

    @Test
    fun staysBounded() {
        val cache = MediaInfoCache<Int>(maxEntries = 4)
        repeat(50) { cache.getOrCompute("k$it") { it } }
        assertTrue(cache.size <= 4)
    }

    @Test
    fun clearEmptiesCache() {
        val cache = MediaInfoCache<Int>()
        cache.getOrCompute("a") { 1 }
        cache.clear()
        assertEquals(0, cache.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveCapacity() {
        MediaInfoCache<Int>(0)
    }
}
