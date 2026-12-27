package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ImageEvidenceTest {
    private val review = ImageEvidence("a", BuildCheck.MATCH, "ref",
        RomComparison("boot", "a", "a", BuildCheck.MATCH), "checked", "settings")

    @Test fun sameImageOperationsKeepEvidence() {
        assertEquals(review, review.afterTask("a", false, null))
        val unrelated = review.copy(rom = RomComparison("boot", "b", "b", BuildCheck.MATCH))
        assertNull(unrelated.afterTask("a", false, null).rom)
    }

    @Test fun differentImageAndDeletionClearEverything() {
        assertEquals(ImageEvidence("b"), review.afterTask("b", false, null))
        assertEquals(ImageEvidence(null), review.afterTask(null, false, null))
    }

    @Test fun freshSourcesNeverInheritEarlierOtaResults() {
        assertEquals(ImageEvidence("a"), review.afterTask("a", true, null))
        assertEquals(ImageEvidence("a", BuildCheck.DEVICE), review.afterTask("a", false, BuildCheck.DEVICE))
        assertEquals(ImageEvidence("b", BuildCheck.UNKNOWN), review.afterTask("b", false, BuildCheck.UNKNOWN))
    }
}
