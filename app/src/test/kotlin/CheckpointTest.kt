package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class CheckpointTest {
    @Test fun onlyFlagsNewlyPresentFolders() {
        val before = Snapshot(1L, mapOf("same" to "Present", "again" to "Disable marker", "gone" to "Present"))
        val now = Snapshot(2L, mapOf("same" to "Present", "new" to "Present", "again" to "Present",
            "off" to "Disable marker", "pending" to "Removal pending"))
        assertEquals(listOf("again", "new"), reviewCandidates(before, now))
        assertTrue(reviewCandidates(now, now).isEmpty())
    }

    @Test fun searchByNameOrPurpose() {
        assertEquals("MMRL", findGuides(" mmrl ").single().name)
        assertEquals(2, findGuides("backup").size)
        assertTrue(findGuides("missing project").isEmpty())
        assertEquals(8, findGuides("").size)
    }
}
