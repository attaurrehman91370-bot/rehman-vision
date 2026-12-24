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
    @Test fun legacyUriStateMigratesToEveryDuplicateClipInstance() {
        val migrated = ClipInstanceIdentity.migrateLegacyEntries(
            uris = listOf("content://media/video/1", "content://media/video/1"),
            ids = listOf("first", "second"),
            entries = mapOf("content://media/video/1" to listOf(120L, 240L))
        )
        assertEquals(listOf(120L, 240L), migrated["clip:first"])
        assertEquals(listOf(120L, 240L), migrated["clip:second"])
        org.junit.Assert.assertFalse(migrated.containsKey("content://media/video/1"))
    }

    @Test fun existingStableStateWinsDuringLegacyMigration() {
        val migrated = ClipInstanceIdentity.migrateLegacyEntries(
            uris = listOf("content://media/video/1", "content://media/video/1"),
            ids = listOf("first", "second"),
            entries = mapOf(
                "content://media/video/1" to 100L,
                "clip:first" to 50L
            )
        )
        assertEquals(50L, migrated["clip:first"])
        assertEquals(100L, migrated["clip:second"])
    }

}
