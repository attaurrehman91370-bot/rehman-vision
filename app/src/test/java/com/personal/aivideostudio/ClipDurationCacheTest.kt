package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipDurationCacheTest {
    @Test
    fun storesAndReturnsDurationByEffectiveTimelineKey() {
        val cache = ClipDurationCache()
        cache.put("clip-a|trim=0:5000|speed=1", 5000L)
        assertEquals(5000L, cache.get("clip-a|trim=0:5000|speed=1"))
        assertNull(cache.get("clip-a|trim=100:5000|speed=1"))
    }

    @Test
    fun evictsLeastRecentlyUsedEntryAtCapacity() {
        val cache = ClipDurationCache(capacity = 2)
        cache.put("a", 1000L)
        cache.put("b", 2000L)
        cache.get("a")
        cache.put("c", 3000L)
        assertEquals(1000L, cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals(3000L, cache.get("c"))
    }

    @Test
    fun ignoresInvalidEntriesAndClears() {
        val cache = ClipDurationCache()
        cache.put("", 1000L)
        cache.put("zero", 0L)
        assertEquals(0, cache.size())
        cache.put("valid", 1000L)
        cache.clear()
        assertEquals(0, cache.size())
    }
}
