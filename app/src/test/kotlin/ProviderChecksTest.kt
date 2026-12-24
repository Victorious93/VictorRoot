package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ProviderChecksTest {
    private val symbols = "CONFIG_KALLSYMS=y\r\n"
    private val full = symbols + "CONFIG_KALLSYMS_ALL=y"
    private fun check(value: String) = inspectConfig(value.byteInputStream())

    @Test fun distinguishesOptions() {
        assertEquals(ConfigResult.FULL, check(full))
        assertEquals(ConfigResult.LIMITED, check(symbols + "# CONFIG_KALLSYMS_ALL is not set"))
        assertEquals(ConfigResult.LIMITED, check(symbols + "CONFIG_KALLSYMS_ALL=n"))
        assertEquals(ConfigResult.MISSING, check("# CONFIG_KALLSYMS is not set"))
    }

    @Test fun incompleteAndAmbiguousStayUnknown() {
        for (input in listOf("", symbols, "CONFIG_KALLSYMS_ALL=y", symbols + full,
            full + "\nCONFIG_KALLSYMS=n", full + "\nCONFIG_KALLSYMS=m", full + "_fake")) {
            assertEquals(ConfigResult.UNKNOWN, check(input))
        }
    }

    @Test fun rejectsOversizedOrBinaryFiles() {
        assertThrows(IllegalArgumentException::class.java) { check("a".repeat(2097153)) }
        assertThrows(IllegalArgumentException::class.java) { check(full + "\u0000") }
        assertThrows(java.io.IOException::class.java) { inspectConfig(byteArrayOf(0xff.toByte()).inputStream()) }
    }

    @Test fun listsKernelPatchManagersSeparately() {
        assertTrue(providerManagers(RootMethod.APATCH).containsAll(setOf("me.bmax.apatch", "me.yuki.folk")))
    }

    @Test fun eachManagerHasExactlyOneProviderExceptShizuku() {
        for (manager in managers) {
            val expected = if (manager.name == "Shizuku") 0 else 1
            assertEquals(expected, RootMethod.entries.count { manager.id in providerManagers(it) })
        }
    }
}
