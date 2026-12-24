package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ClipInstanceIdentityTest {
    @Test fun duplicateUrisKeepSeparateStableIdsWhenRestored() {
        val ids = ClipInstanceIdentity.restoreIds(
            savedUris = listOf("content://media/video/1", "content://media/video/1", "content://media/video/2"),
            savedIds = listOf("first", "second", "third"),
            incomingUris = listOf("content://media/video/1", "content://media/video/2", "content://media/video/1")
        )
        assertEquals(listOf("first", "third", "second"), ids)
        assertEquals(3, ids.distinct().size)
    }

    @Test fun newDuplicateOccurrenceGetsFreshId() {
        val ids = ClipInstanceIdentity.restoreIds(
            savedUris = listOf("content://media/video/1"),
            savedIds = listOf("existing"),
            incomingUris = listOf("content://media/video/1", "content://media/video/1"),
            newId = { "new-instance" }
        )
        assertEquals("existing", ids[0])
        assertEquals("new-instance", ids[1])
        assertNotEquals(ids[0], ids[1])
    }

    @Test fun stateKeysAreNamespacedByInstanceId() {
        assertEquals("clip:first", ClipInstanceIdentity.key("first"))
        assertNotEquals(ClipInstanceIdentity.key("first"), ClipInstanceIdentity.key("second"))
    }
}
