package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

class MarkerChangeTest {
    private val baseline = Snapshot(1L, mapOf("demo" to PRESENT, "other" to DISABLED))
    private val plan = ModulePlan(baseline, "demo")

    private fun setup(dir: File) {
        File(dir, "demo").mkdir()
        File(dir, "other").mkdir()
        File(dir, "other/disable").createNewFile()
    }

    // Run only in the temporary directory with a simulated UID. No su or Android paths.
    private fun runIn(dir: File, request: ModulePlan = plan, uid: Int = 0): Boolean {
        val script = markerScript(request)
            .replace("/data/adb/modules", ".")
            .replace("/data/adb", ".")
            .replace("PATH=/system/bin", "PATH=/usr/bin:/bin")
            .replace("\$(id -u)", uid.toString())
        require("/data/" !in script)
        return ProcessBuilder("/bin/sh", "-c", script).directory(dir).start().waitFor() == 0
    }

    @Test fun toggleAndRestore(@TempDir dir: File) {
        setup(dir)
        assertFalse(runIn(dir, uid = 1000))
        assertTrue(runIn(dir))
        assertTrue(File(dir, "demo/disable").isFile)
        assertFalse(runIn(dir))
        assertTrue(runIn(dir, plan.copy(restoring = true)))
        assertFalse(File(dir, "demo/disable").exists())
        assertTrue(File(dir, "other/disable").exists())
        assertTrue(runIn(dir, ModulePlan(baseline, "other")))
        assertFalse(File(dir, "other/disable").exists())
    }

    @Test fun rejectsDriftAndPendingOperations(@TempDir dir: File) {
        setup(dir)
        for (name in listOf("other/update", "demo/remove", "unexpected")) {
            val item = File(dir, name)
            item.createNewFile()
            assertFalse(runIn(dir))
            assertFalse(File(dir, "demo/disable").exists())
            item.delete()
        }
        File(dir, "other/disable").delete()
        assertFalse(runIn(dir))
    }

    @Test fun rejectsLinksAndNonemptyFiles(@TempDir dir: File) {
        setup(dir)
        val file = File(dir, "other/disable")
        file.writeText("keep")
        val enable = ModulePlan(baseline, "other")
        assertFalse(runIn(dir, enable))
        assertEquals("keep", file.readText())
        val link = File(dir, "demo/disable")
        Files.createSymbolicLink(link.toPath(), file.toPath())
        assertFalse(runIn(dir))
        assertEquals("keep", file.readText())
    }
}
