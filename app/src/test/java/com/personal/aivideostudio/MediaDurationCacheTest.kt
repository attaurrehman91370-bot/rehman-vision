package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaDurationCacheTest {
    @Test
    fun storesAndReturnsDurationByUriKey() {
        val cache = MediaDurationCache()
        cache.put("content://media/1", 12_000L)

        assertEquals(12_000L, cache.get("content://media/1"))
    }

    @Test
    fun evictsLeastRecentlyUsedEntryWhenCapacityIsReached() {
        val cache = MediaDurationCache(capacity = 2)
        cache.put("one", 1_000L)
        cache.put("two", 2_000L)
        cache.get("one")
        cache.put("three", 3_000L)

        assertEquals(1_000L, cache.get("one"))
        assertNull(cache.get("two"))
        assertEquals(3_000L, cache.get("three"))
        assertEquals(2, cache.size())
    }

    @Test
    fun ignoresBlankKeysAndNonPositiveDurations() {
        val cache = MediaDurationCache()
        cache.put("", 1_000L)
        cache.put("invalid", 0L)
        cache.put("negative", -1L)

        assertEquals(0, cache.size())
    }

    @Test
    fun clearRemovesCachedDurations() {
        val cache = MediaDurationCache()
        cache.put("one", 1_000L)
        cache.clear()

        assertNull(cache.get("one"))
    }
}
