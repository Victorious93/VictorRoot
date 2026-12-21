package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DashboardTest {
    @Test fun acceptsOnlyExpectedBootValues() {
        assertEquals("Locked", BootField.LOCK.decode("1\n"))
        assertEquals("Unlocked", BootField.LOCK.decode("0"))
        assertEquals("Orange", BootField.VERIFIED.decode("orange"))
        assertEquals("B", BootField.SLOT.decode("_b"))
        for (field in BootField.values()) {
            for (bad in listOf(null, "", "green\nred", "denied", "_c", "01")) {
                assertNull(field.decode(bad))
            }
        }
    }

    @Test fun batteryUsesTenthsAndRejectsSentinels() {
        assertEquals("32.7 °C", batteryTemperature(327))
        assertEquals("-1.0 °C", batteryTemperature(-10))
        assertNull(batteryTemperature(Int.MIN_VALUE))
        assertNull(batteryTemperature(9000))
    }

    @Test fun onlyRecognizedNumericVersionsAreDisplayed() {
        assertEquals("28.1", clientReport("28.1:MAGISKSU\n").version)
        assertEquals("122", clientReport("122:KernelSU").version)
        assertEquals(ClientFamily.APATCH, clientReport("custom:APatch").family)
        for (raw in listOf(null, "custom:APatch", "9:Other", "1:KernelSU\n0", "123456789:MAGISKSU")) {
            assertNull(clientReport(raw).version)
        }
    }

    @Test fun oldBaselinesDoNotImplyBootChanges() {
        val before = Snapshot(1L, emptyMap())
        val after = Snapshot(2L, mapOf("Boot slot" to "B"))
        assertEquals(listOf("Boot slot · Cannot compare"), compareScans(before, after, false))
    }
}
