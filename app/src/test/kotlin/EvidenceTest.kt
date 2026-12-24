package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class EvidenceTest {
    private fun scan(vararg visible: String) =
        managers.associateWith { if (it.name in visible) Status.Visible("1") else Status.Unseen }

    private fun rows(log: Map<EvidenceKind, Observation>, managers: Map<Manager, Status>?, time: Long? = 1L) =
        evidenceRows(log, managers, time).associateBy { it.kind }

    @Test fun startsUnknownAndNeverMergesKinds() {
        val start = rows(emptyMap(), null, null)
        assertEquals(EvidenceKind.entries.size, start.size)
        assertTrue(start.values.all { it.state == EvidenceState.UNKNOWN })
        val visible = rows(emptyMap(), scan("Magisk"))
        assertEquals(EvidenceState.OBSERVED, visible.getValue(EvidenceKind.MANAGER).state)
        assertEquals(EvidenceState.UNKNOWN, visible.getValue(EvidenceKind.PRIVILEGE).state)
        assertTrue(visible.getValue(EvidenceKind.ZYGISK).detail.contains("no check"))
    }

    @Test fun recordsSourceValueAndTime() {
        val log = observe(emptyMap(), EvidenceKind.PRIVILEGE, CheckResult.GRANTED.title, 1000L, scan("APatch"))
        val row = rows(log, scan("APatch")).getValue(EvidenceKind.PRIVILEGE)
        assertEquals(EvidenceState.OBSERVED, row.state)
        assertTrue(row.detail.startsWith(CheckResult.GRANTED.title))
        assertEquals(setOf("APatch"), log.getValue(EvidenceKind.PRIVILEGE).managers)
    }

    @Test fun providerChangeMakesEarlierChecksStale() {
        var log = observe(emptyMap(), EvidenceKind.PRIVILEGE, "UID 0", 1L, scan("Magisk"))
        log = observe(log, EvidenceKind.CLIENT, "MagiskSU", 2L, scan("Magisk"))
        val after = rows(log, scan("KernelSU"))
        assertEquals(EvidenceState.STALE, after.getValue(EvidenceKind.PRIVILEGE).state)
        assertEquals(EvidenceState.STALE, after.getValue(EvidenceKind.CLIENT).state)
        // Shizuku is not a root provider, so it does not invalidate root evidence.
        assertEquals(EvidenceState.OBSERVED, rows(log, scan("Magisk", "Shizuku")).getValue(EvidenceKind.CLIENT).state)
        // Without a finished scan there is nothing to compare against.
        assertEquals(EvidenceState.OBSERVED, rows(log, null).getValue(EvidenceKind.PRIVILEGE).state)
    }

    @Test fun rejectsKindsWithoutAnObservation() {
        assertThrows(IllegalArgumentException::class.java) { observe(emptyMap(), EvidenceKind.ZYGISK, "x", 1L, null) }
        assertThrows(IllegalArgumentException::class.java) { observe(emptyMap(), EvidenceKind.MANAGER, "x", 1L, null) }
    }
}
