package com.victorious.victorroot

import java.io.File
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ModulePlanTest {
    private val baseline = Snapshot(1000, mapOf("one" to PRESENT, "two" to DISABLED))
    private val plan = ModulePlan(baseline, "one")
    private val changed = Snapshot(2000, mapOf("one" to DISABLED, "two" to DISABLED))

    @Test fun requiresFreshSafeBaseline() {
        assertTrue(eligibleBaseline(baseline, 121000))
        assertFalse(eligibleBaseline(baseline, 121001))
        assertFalse(eligibleBaseline(baseline, 999))
        assertFalse(eligibleBaseline(null, 1000))
        assertFalse(eligibleBaseline(Snapshot(1000, mapOf("../x" to PRESENT)), 1000))
        assertFalse(eligibleBaseline(Snapshot(1000, mapOf("one" to "Removal pending")), 1000))
        assertThrows(IllegalArgumentException::class.java) { ModulePlan(baseline, "missing") }
    }

    @Test fun requiresExactChangeAndSeparateRestoration() {
        assertEquals(MarkerResult.UNKNOWN, plan.check(baseline))
        assertEquals(MarkerResult.UNKNOWN, plan.check(null))
        assertEquals(MarkerResult.UNCHANGED, plan.check(baseline.copy(time = 2000)))
        assertEquals(MarkerResult.MATCH, plan.check(changed))
        assertEquals(MarkerResult.MATCH, plan.copy(restoring = true).check(baseline.copy(time = 3000)))
        assertEquals(MarkerResult.UNCHANGED, plan.copy(restoring = true).check(changed))
        assertEquals(MarkerResult.MATCH, ModulePlan(baseline, "two").check(Snapshot(2000, mapOf("one" to PRESENT, "two" to PRESENT))))
    }

    @Test fun concurrentChangesAndIncompleteScansCannotPass() {
        assertEquals(MarkerResult.DRIFT, plan.check(Snapshot(2000, mapOf("one" to DISABLED))))
        assertEquals(MarkerResult.DRIFT, plan.check(Snapshot(2000, mapOf("one" to DISABLED, "two" to PRESENT))))
        assertEquals(MarkerResult.UNKNOWN, plan.check(Snapshot(2000, mapOf("one" to "Removal pending", "two" to DISABLED))))
        assertEquals(MarkerResult.UNKNOWN, plan.check(moduleSnapshot(2000, ModuleList(listOf("one · Disable marker"), true))))
    }

    @Test fun savedBaselineCannotBeSilentlyReplaced(@TempDir dir: File) {
        val file = File(dir, "plan")
        PlanStore.replace(file, null, plan)
        assertEquals(plan, PlanStore.read(file))
        assertThrows(IllegalArgumentException::class.java) { PlanStore.replace(file, null, ModulePlan(baseline, "two")) }
        val undo = plan.copy(restoring = true)
        PlanStore.replace(file, plan, undo)
        assertEquals(undo, PlanStore.read(file))
        assertThrows(IllegalArgumentException::class.java) { PlanStore.replace(file, plan, null) }
        PlanStore.replace(file, undo, null)
        assertNull(PlanStore.read(file))
    }

    @Test fun damagedResetRechecksDiskAndProtectsValidPlans(@TempDir dir: File) {
        val file = File(dir, "plan")
        val history = File(dir, "history")
        History.save(history, baseline)
        assertFalse(PlanStore.resetDamaged(file))
        file.writeBytes(byteArrayOf(0, 0, 0, 1))
        assertTrue(PlanStore.resetDamaged(file))
        assertFalse(file.exists())
        file.writeText("invalid")
        assertTrue(PlanStore.resetDamaged(file))
        PlanStore.replace(file, null, plan)
        assertFalse(PlanStore.resetDamaged(file))
        assertEquals(plan, PlanStore.read(file))
        assertEquals(listOf(baseline), History.read(history))
    }

    @Test fun differencesUseTheExpectedTargetRatherThanTheOldState() {
        assertTrue(plan.verify(changed).differences.isEmpty())
        val drift = plan.verify(Snapshot(2000, mapOf("one" to DISABLED, "two" to PRESENT)))
        assertEquals(MarkerResult.DRIFT, drift.result)
        assertEquals(listOf("two · Disable marker → Present"), drift.differences)
        assertEquals(listOf("one · Disable marker → Present"), plan.verify(baseline.copy(time = 2000)).differences)
        assertTrue(plan.verify(null).differences.isEmpty())
        assertTrue(plan.verify(baseline).differences.isEmpty())
        assertTrue(plan.copy(restoring = true).verify(baseline.copy(time = 3000)).differences.isEmpty())
    }
}
