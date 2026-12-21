package com.victorious.victorroot

import java.io.File
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class HistoryTest {
    @Test fun keepsFiveDistinctScansAndClears(@TempDir dir: File) {
        val file = File(dir, "health")
        assertTrue(History.read(file).isEmpty())
        for (i in 1L..7L) {
            val sample = Snapshot(i, mapOf("Battery" to "$i% · Charging"))
            repeat(2) { History.save(file, sample) }
        }
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L), History.read(file).map { it.time })
        assertEquals("7% · Charging", History.read(file).first().values["Battery"])
        History.clear(file)
        assertFalse(file.exists())
    }

    @Test fun failedSavePreservesPriorHistory(@TempDir dir: File) {
        val file = File(dir, "health")
        val original = Snapshot(1, mapOf("Patch" to "today"))
        History.save(file, original)
        assertThrows(IllegalArgumentException::class.java) {
            History.save(file, Snapshot(2, mapOf("Kernel" to "x".repeat(129))))
        }
        assertEquals(listOf(original), History.read(file))
        file.writeText("broken")
        assertThrows(IllegalArgumentException::class.java) { History.save(file, original) }
        assertEquals("broken", file.readText())
        History.clear(file)
    }

    @Test fun blockedAndAbsentReadingsAreNotChanges() {
        val a = Snapshot(1, mapOf("RAM" to "Unavailable", "Battery" to "50%", "Kernel" to "v1"))
        val b = Snapshot(2, mapOf("RAM" to "1 GiB", "Kernel" to "v2", "SELinux" to "Access blocked"))
        assertEquals(listOf("Battery · Cannot compare", "Kernel · v1 → v2", "RAM · Cannot compare",
            "SELinux · Cannot compare"), compareScans(a, b, false))
        assertTrue(compareScans(Snapshot(3, mapOf("x" to "same")), Snapshot(4, mapOf("x" to "same")), false).isEmpty())
    }

    @Test fun moduleComparisonsRequireCompleteUniqueLists() {
        assertNull(moduleSnapshot(1, ModuleList(emptyList(), true)))
        assertNull(moduleSnapshot(1, ModuleList(listOf("a · Present", "a · Disable marker"), false)))
        val a = moduleSnapshot(1, parseModules("BEGIN\npresent:a\npresent:b\nEND\n")!!)!!
        val b = moduleSnapshot(2, parseModules("BEGIN\ndisabled:b\npresent:c\nEND\n")!!)!!
        assertEquals(listOf("a · No longer listed", "b · Present → Disable marker",
            "c · Newly listed (Present)"), compareScans(a, b, true))
    }
}
