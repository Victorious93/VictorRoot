package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class CheckpointDraftTest {
    private val base = Snapshot(100L, mapOf("same" to PRESENT, "again" to DISABLED, "pending" to "Removal pending"))
    private val scan = Snapshot(200L, listOf("same", "again", "new", "pending").associateWith { PRESENT })

    @Test fun usesOnlyLiveInventoryForPlan() {
        assertEquals(listOf("again", "new"), reviewCandidates(base, scan))
        for (id in reviewCandidates(base, scan)) {
            val draft = requireNotNull(checkpointDraft(base, scan, id, 201L))
            assertEquals(scan, draft.before)
            assertEquals(DISABLED, draft.target)
            assertFalse(draft.restoring)
        }
        for (id in listOf("same", "missing", "pending")) assertNull(checkpointDraft(base, scan, id, 201L))
    }

    @Test fun rejectsUnsafeComparisons() {
        assertNull(checkpointDraft(base, null, "new", 201L))
        assertNull(checkpointDraft(base, scan, "new", 120201L))
        assertNull(checkpointDraft(base, scan, "new", 199L))
        assertNull(checkpointDraft(base.copy(time = 200L), scan, "new", 201L))
        for (state in listOf(DISABLED, "Removal pending")) {
            assertNull(checkpointDraft(base, scan.copy(values = scan.values + ("new" to state)), "new", 201L))
        }
        assertNull(checkpointDraft(base, scan.copy(values = scan.values + ("other" to "Removal pending")), "new", 201L))
    }
}
