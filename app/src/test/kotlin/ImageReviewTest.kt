package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ImageReviewTest {
    private val digest = "ab12".repeat(16)

    @Test fun allowsExactDigestWithCaseAndSurroundingWhitespace() {
        assertEquals(ReferenceCheck.MATCH, checkReference(" " + digest.uppercase() + "\n", digest))
        assertEquals(ReferenceCheck.EMPTY, checkReference("", digest))
        assertTrue(ReferenceCheck.MATCH.permitsPreview)
        assertTrue(ReferenceCheck.EMPTY.permitsPreview)
    }

    @Test fun rejectsMalformedAndWrongReferences() {
        for (value in listOf("a", "g".repeat(64), digest + "x", digest + "  file.img")) {
            assertEquals(ReferenceCheck.INVALID, checkReference(value, digest))
        }
        assertEquals(ReferenceCheck.MISMATCH, checkReference("f".repeat(64), digest))
        assertFalse(ReferenceCheck.MISMATCH.permitsPreview)
        assertFalse(ReferenceCheck.INVALID.permitsPreview)
    }

    @Test fun blocksUnknownOrInsufficientWorkspaceWithoutIntegerOverflow() {
        val size = 512L * 1024 * 1024
        val needed = estimatedWorkspace(size)
        assertTrue(needed > Int.MAX_VALUE)
        for (available in listOf(-1L, 0L, needed - 1)) {
            assertThrows(PatchProblem::class.java) { checkWorkspace(size, available) }
        }
        checkWorkspace(size, needed)
        assertThrows(IllegalArgumentException::class.java) { estimatedWorkspace(size + 1) }
    }
}
