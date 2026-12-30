package com.victorious.victorroot

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FirewallTest {
    private class Stub(output: String, val exit: Int = 0, var running: Boolean = false) : Process() {
        val source = ByteArrayInputStream(output.toByteArray())
        override fun getInputStream() = source
        override fun getErrorStream() = ByteArrayInputStream(byteArrayOf())
        override fun getOutputStream() = ByteArrayOutputStream()
        override fun waitFor() = error("Unbounded wait")
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
            assertEquals(20, unit.toSeconds(timeout))
            return !running
        }
        override fun isAlive() = running
        override fun exitValue() = exit
        override fun destroy() { running = false }
    }

    @Test fun parsesThePackageList() {
        val out = """
            package:com.example.game uid:10234
            package:org.fdroid.fdroid uid:10101
            package:com.example.game uid:10234
            package:bad;rm uid:10300
            package:com.example.system uid:1000
            package:com.example.work uid:1010222
            garbage
        """.trimIndent()
        assertEquals(
            listOf(FirewallApp("com.example.game", 10234), FirewallApp("com.example.work", 1010222), FirewallApp("org.fdroid.fdroid", 10101)),
            Firewall.parseApps(out),
        )
    }

    @Test fun onlyAppUidsCount() {
        assertTrue(Firewall.isAppUid(10000))
        assertTrue(Firewall.isAppUid(1019999))
        assertFalse(Firewall.isAppUid(1000))
        assertFalse(Firewall.isAppUid(9999))
        assertFalse(Firewall.isAppUid(20000))
        assertFalse(Firewall.isAppUid(-10234))
    }

    @Test fun applyScriptBlocksEachUidInBothTables() {
        val s = Firewall.applyScript(listOf(10234, 10101))
        assertTrue(s.contains("[ \"\$(id -u)\" = 0 ] || exit 1"))
        for (t in listOf("iptables", "ip6tables")) {
            assertTrue(s.contains("$t -w -I OUTPUT 1 -j victorroot_fw"))
            assertTrue(s.contains("$t -w -A victorroot_fw -m owner --uid-owner 10101 -j DROP || exit 1"))
            assertTrue(s.contains("$t -w -A victorroot_fw -m owner --uid-owner 10234 -j DROP || exit 1"))
        }
        assertEquals(4, Regex("--uid-owner").findAll(s).count())
        assertThrows(IllegalArgumentException::class.java) { Firewall.applyScript(listOf(10234, 1000)) }
        assertFalse(Firewall.applyScript(emptyList()).contains("--uid-owner"))
    }

    @Test fun clearRemovesHookAndChainEverywhere() {
        for (t in listOf("iptables", "ip6tables")) {
            assertTrue(Firewall.CLEAR.contains("for i in 1 2 3 4 5; do $t -w -D OUTPUT -j victorroot_fw 2>/dev/null || break; done"))
            assertTrue(Firewall.CLEAR.contains("$t -w -X victorroot_fw"))
        }
        assertTrue(Firewall.CLEAR.trimEnd().endsWith("exit 0"))
    }

    @Test fun readsTheChain() {
        val out = "HOOKED\n-N victorroot_fw\n-A victorroot_fw -m owner --uid-owner 10234 -j DROP\n-A victorroot_fw -m owner --uid-owner 1000 -j DROP\n"
        assertEquals(FirewallState(true, setOf(10234)), Firewall.parseState(out))
        assertEquals(FirewallState(false, emptySet()), Firewall.parseState("UNHOOKED\n"))
        assertNull(Firewall.parseState("Permission denied"))
    }

    @Test fun runnerReturnsExitAndOutput() {
        assertEquals(0 to "UNHOOKED\n", Firewall.run(Firewall.READ) { Stub("UNHOOKED\n") })
        assertEquals(1 to "", Firewall.run(Firewall.CLEAR) { Stub("", exit = 1) })
        assertNull(Firewall.run(Firewall.READ) { Stub("", running = true) })
        assertNull(Firewall.run(Firewall.READ) { throw java.io.IOException("error=2, No such file") })
    }
}
