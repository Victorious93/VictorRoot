package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SystemHealthTest {
    @Test fun handlesScaledChargeAndInvalidExtras() {
        assertEquals("0%", charge(0, 100))
        assertEquals("50%", charge(1, 2))
        assertEquals("100%", charge(Int.MAX_VALUE, Int.MAX_VALUE))
        assertNull(charge(-1, 100))
        assertNull(charge(101, 100))
        assertNull(charge(0, 0))
    }

    @Test fun rejectsImpossibleCapacity() {
        assertNull(capacity(0, 0))
        assertNull(capacity(-1, 1))
        assertNull(capacity(2, 1))
        assertTrue(capacity(0, 1073741824L)!!.endsWith("GiB available"))
    }

    @Test fun unknownThermalValuesStayUnknown() {
        assertNull(thermal(-1))
        assertNull(thermal(7))
        assertEquals("None reported", thermal(0))
        assertEquals("Critical", thermal(4))
    }

    @Test fun independentReadingsSurviveDeniedOrMissingServices() {
        val rows = listOf(
            reading("a") { throw SecurityException("private") },
            reading("b") { error("private") },
            reading("c") { null },
            reading("d") { "Charging" }
        )
        assertEquals(listOf("Access blocked", "Unavailable", "Unavailable", "Charging"),
            rows.map { it.value })
    }
}
