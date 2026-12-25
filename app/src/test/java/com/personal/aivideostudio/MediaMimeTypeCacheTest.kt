package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaMimeTypeCacheTest {
    @Test
    fun storesMimeTypesByUriKey() {
        val cache = MediaMimeTypeCache()
        cache.put("content://media/video/1", "video/mp4")
        assertEquals("video/mp4", cache.get("content://media/video/1"))
    }

    @Test
    fun evictsLeastRecentlyUsedEntryAtCapacity() {
        val cache = MediaMimeTypeCache(2)
        cache.put("a", "video/mp4")
        cache.put("b", "image/jpeg")
        cache.get("a")
        cache.put("c", "video/webm")
        assertEquals("video/mp4", cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals("video/webm", cache.get("c"))
    }

    @Test
    fun ignoresBlankKeysAndMimeTypes() {
        val cache = MediaMimeTypeCache()
        cache.put("", "video/mp4")
        cache.put("a", "")
        assertEquals(0, cache.size())
    }

    @Test
    fun clearRemovesAllEntries() {
        val cache = MediaMimeTypeCache()
        cache.put("a", "video/mp4")
        cache.clear()
        assertEquals(0, cache.size())
    }
}
