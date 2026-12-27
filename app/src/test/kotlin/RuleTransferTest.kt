// Victorious <Victorious93@users.noreply.github.com>
package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RuleTransferTest {
    private val uid = LocalAction.UID
    private val scan = LocalAction.MODULES
    private val rules = DiagnosticRules(setOf(uid), setOf(scan), mapOf(scan to "app.one"))
    private fun parse(value: String) = DiagnosticRules.read(value.byteInputStream(), setOf("app.one"))

    @Test fun roundTripAndBlankFields() {
        assertEquals(rules, parse(rules.encode()))
        val empty = DiagnosticRules(emptySet(), emptySet(), emptyMap())
        assertEquals(empty, parse(empty.encode()))
        assertEquals(rules, rules.merge(empty))
    }

    @Test fun mergeOnlyAddsRestrictions() {
        val other = DiagnosticRules(setOf(scan), setOf(uid), mapOf(uid to "app.two"))
        val result = rules.merge(other)
        assertEquals(setOf(uid, scan), result.blocks)
        assertEquals(result.blocks, result.single)
        assertEquals(mapOf(uid to "app.two", scan to "app.one"), result.packages)
        assertThrows(IllegalArgumentException::class.java) {
            rules.merge(other.copy(packages = mapOf(scan to "app.two")))
        }
    }

    @Test fun rejectsBadInput() {
        val text = rules.encode()
        for (bad in listOf(text.replace("true", "1"), text.replace("MODULES", "UID"),
            text.replace("app.one", "unknown"), text.replace("-1", "-2"),
            text + "\nextra", "x".repeat(2049), text.substringBefore("MODULES"))) {
            assertThrows(IllegalArgumentException::class.java) { parse(bad) }
        }
    }
}
