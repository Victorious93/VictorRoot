package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModificationAdviceTest {
    @Test fun minimumVersionsDiffer() {
        assertTrue(modificationAdvice(26, true).contains("requires"))
        assertTrue(modificationAdvice(27, true).contains("Zygisk"))
        assertTrue(modificationAdvice(27, false).contains("requires"))
        assertTrue(modificationAdvice(28, false).contains("erase app data"))
    }

    @Test fun laterVersionsRemainUnverified() {
        for (system in listOf(true, false)) {
            assertTrue(modificationAdvice(38, system).contains("beyond"))
        }
    }
}
