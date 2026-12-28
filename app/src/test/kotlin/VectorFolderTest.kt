package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class VectorFolderTest {
    private fun marker(entries: String, end: String = "END") =
        parseModules("BEGIN\n$entries\n$end")?.vectorFolder

    @Test fun distinguishesFolderMarkers() {
        assertEquals("Present", marker("present:zygisk_vector"))
        assertEquals("Disable marker", marker("disabled:zygisk_vector"))
        assertEquals("Removal pending", marker("removal:zygisk_vector", "MORE"))
        assertEquals("Conflicting entries", marker("present:zygisk_vector\ndisabled:zygisk_vector"))
    }

    @Test fun incompleteAndSimilarNamesDoNotConfirmAnything() {
        assertEquals("Not listed", marker("present:zygisk_vector_old"))
        assertEquals("Unknown (partial scan)", marker("SKIP"))
        assertEquals("Unknown (partial scan)", marker("present:other", "MORE"))
        assertNull(marker("invalid:zygisk_vector"))
    }
}
