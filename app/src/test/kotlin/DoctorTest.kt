package com.victorious.victorroot

import java.io.File
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class DoctorTest {
    private fun scan(vararg states: Pair<String, Status>): Map<Manager, Status> {
        val given = states.toMap()
        return managers.associateWith { given[it.name] ?: Status.Unseen }
    }

    @Test fun providerFindingsKeepUnknownBlockedAndClearApart() {
        assertEquals(Level.UNKNOWN, providerFinding(null).level)
        assertEquals(Level.UNKNOWN, providerFinding(scan()).level)
        assertEquals(Level.UNKNOWN, providerFinding(scan("Shizuku" to Status.Visible("13"))).level)
        assertEquals(Level.BLOCKED, providerFinding(scan("Magisk" to Status.Restricted)).level)
        val one = providerFinding(scan("KernelSU Next" to Status.Visible("1.0")))
        assertEquals(Level.CLEAR, one.level)
        assertTrue(one.observation.contains("does not confirm root"))
        val two = providerFinding(scan("Magisk" to Status.Visible(null), "APatch" to Status.Visible("1")))
        assertEquals(Level.ATTENTION, two.level)
        assertTrue(two.observation.contains("Magisk") && two.observation.contains("APatch"))
    }

    @Test fun readingsMapToLevels() {
        val health = listOf(
            Reading("App storage volume", "0.50 of 64 GiB available", Signal.TIGHT),
            Reading("Battery", "80%", Signal.ABOVE),
            Reading("Thermal stress", "Access blocked"),
            Reading("SELinux", "Unavailable"))
        val findings = doctorFindings(scan(), health, RecoveryFiles(1, 1, 5L)).associateBy { it.area }
        assertEquals(Level.ATTENTION, findings.getValue("Storage").level)
        assertNotNull(findings.getValue("Storage").next)
        assertEquals(Level.CLEAR, findings.getValue("Battery").level)
        assertEquals(Level.BLOCKED, findings.getValue("Thermal stress").level)
        assertEquals(Level.UNKNOWN, findings.getValue("SELinux").level)
    }

    @Test fun sortsMostPressingFirst() {
        val levels = doctorFindings(scan(), emptyList(), RecoveryFiles(0, 0, null)).map { it.level.ordinal }
        assertEquals(levels.sorted(), levels)
        assertEquals(Level.ATTENTION, doctorFindings(scan(), emptyList(), RecoveryFiles(0, 0, null)).first().level)
    }

    @Test fun recoveryFilesReportMissingUnreadableAndSaved() {
        assertEquals(Level.UNKNOWN, recoveryFindings(null).single().level)
        val none = recoveryFindings(RecoveryFiles(0, 0, null))
        assertTrue(none.all { it.level == Level.ATTENTION })
        val unreadable = recoveryFindings(RecoveryFiles(null, null, null))
        assertTrue(unreadable.all { it.level == Level.UNKNOWN })
        val saved = recoveryFindings(RecoveryFiles(2, 3, 1000L))
        assertTrue(saved.all { it.level == Level.CLEAR })
        assertTrue(saved.first().observation.startsWith("2 private original image copies"))
    }

    @Test fun countsOnlyNamedImagesAndReadsCheckpoints(@TempDir dir: File) {
        val installer = File(dir, "installer")
        val checkpoints = File(dir, "module-checkpoints.bin")
        assertEquals(RecoveryFiles(0, 0, null), readRecoveryFiles(installer, checkpoints))
        installer.mkdirs()
        File(installer, "stock-" + "a".repeat(64) + ".img").writeText("x")
        File(installer, "candidate-1.img").writeText("x")
        History.save(checkpoints, Snapshot(42L, mapOf("demo" to PRESENT)))
        assertEquals(RecoveryFiles(1, 1, 42L), readRecoveryFiles(installer, checkpoints))
        checkpoints.writeText("damaged")
        assertNull(readRecoveryFiles(installer, checkpoints).checkpoints)
    }
}
