package com.victorious.victorroot

import java.io.File
import java.nio.file.Files
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ToolboxTest {
    @Test fun aliasesAndConflicts(@TempDir dir: File) {
        val a = File(dir, "a").apply { mkdir() }
        val b = File(dir, "b").apply { mkdir() }
        val real = File(a, "toybox").apply { writeText("fixture"); setExecutable(true) }
        val link = File(b, "toybox")
        Files.createSymbolicLink(link.toPath(), real.toPath())
        fun row() = scanToolbox("$a:$b", emptyList()).rows.single { it.name == "toybox" }
        assertFalse(row().conflict)
        assertEquals(2, row().candidates.size)
        link.delete()
        link.writeText("other")
        link.setExecutable(true)
        assertTrue(row().conflict)
        assertEquals(real.path, row().candidates.first().path)
    }

    @Test fun brokenAndMissing(@TempDir dir: File) {
        Files.createSymbolicLink(File(dir, "busybox").toPath(), File(dir, "absent").toPath())
        File(dir, "grep").writeText("data")
        val scan = scanToolbox("$dir:$dir/:.:$dir/missing:", emptyList())
        assertEquals(1, scan.folders.size)
        assertTrue(scan.findings.any { it.contains("Repeated") })
        assertTrue(scan.findings.any { it.contains("relative") })
        assertTrue(scan.findings.any { it.contains("missing") })
        assertTrue(scan.findings.any { it.contains("Broken link") })
        assertTrue(scan.rows.single { it.name == "grep" }.visible.isEmpty())
    }

    @Test fun outsidePath(@TempDir dir: File) {
        File(dir, "id").apply { writeText("fixture"); setExecutable(true) }
        val row = scanToolbox(null, listOf(dir.path)).rows.single { it.name == "id" }
        assertEquals(1, row.visible.size)
        assertTrue(row.candidates.isEmpty())
    }
}