package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ReviewTest {
    @Test fun respectsThresholdsAndMissingData() {
        assertEquals(Signal.POWER, batterySignal(1, 5, true))
        assertEquals(Signal.LOW, batterySignal(20, 100, false))
        assertEquals(Signal.UNKNOWN, batterySignal(10, 100, null))
        assertEquals(Signal.ABOVE, batterySignal(Int.MAX_VALUE, Int.MAX_VALUE, null))
        assertEquals(Signal.UNKNOWN, batterySignal(-1, 0, false))
        assertEquals(Signal.UNKNOWN, storageSignal(11, 10))
        assertEquals(Signal.TIGHT, storageSignal(1073741823, 2147483648L))
        assertEquals(Signal.SPACE, storageSignal(1073741824, 2147483648L))
    }

    @Test fun reportExcludesIdentifiersAndArbitraryText() {
        val body = report(0, listOf(
            Reading("Battery", "secret\nrun this", Signal.LOW),
            Reading("secret-module", "secret", Signal.HOT),
            Reading("Kernel", "secret-kernel"),
            Reading("SELinux", "secret", Signal.PERMISSIVE)
        ))
        assertFalse(body.contains("secret"))
        assertFalse(body.contains("run this"))
        assertFalse(body.contains("Severe"))
        assertTrue(body.contains("1970-01-01T00:00:00Z"))
        assertTrue(body.contains("20% or less"))
        assertTrue(body.contains("Permissive"))
        assertTrue(body.contains("System RAM · Unavailable"))
    }

    @Test fun missingOrAmbiguousEvidenceCannotProduceAdvice() {
        val entry = Reading("Thermal stress", "Severe", Signal.HOT)
        assertTrue(report(1, listOf(entry)).contains("Pause demanding tasks"))
        assertFalse(report(1, listOf(entry, entry)).contains("Pause demanding tasks"))
        assertFalse(report(1, emptyList()).contains("No thermal stress"))
    }
}
