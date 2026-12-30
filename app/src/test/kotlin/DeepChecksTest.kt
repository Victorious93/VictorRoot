package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DeepChecksTest {
    private fun level(f: List<DeepFinding>, title: String) = f.single { it.title.startsWith(title) }.level

    @Test fun cleanLockedPhone() {
        val f = DeepChecks.read("VB=green\nVBMETA=locked\nVERITY=enforcing\nHOSTS=2\n")
        assertEquals(DeepLevel.OK, level(f, "Verified boot"))
        assertEquals(DeepLevel.OK, level(f, "System checking"))
        assertEquals(DeepLevel.OK, level(f, "System partitions"))
        assertEquals(DeepLevel.OK, level(f, "Setuid files"))
        assertEquals(DeepLevel.OK, level(f, "Hosts file"))
        assertTrue(f.none { it.level == DeepLevel.ATTENTION || it.level == DeepLevel.RISK })
    }

    @Test fun rootedPhoneFindings() {
        val out = """
            VB=orange
            VERITY=disabled
            RW=/system
            RW=/data
            SUID=/system/bin/evil
            SU=/system/bin/su
            BOOT=/data/adb/service.d/start.sh
            BOOT=/data/adb/service.d/start.sh
            HOSTS=12000
            SUID=/system/bin/${'$'}(reboot)
        """.trimIndent()
        val f = DeepChecks.read(out)
        assertEquals(DeepLevel.ATTENTION, level(f, "Verified boot"))
        assertEquals(DeepLevel.ATTENTION, level(f, "System checking"))
        assertEquals("Mounted writable: /system. Something could change system files now.", f.single { it.title == "System partitions" }.detail)
        assertEquals("Setuid files in system (1)", f.single { it.title.startsWith("Setuid") }.title)
        assertEquals(DeepLevel.INFO, level(f, "su in system paths"))
        assertEquals("Root boot scripts (1)", f.single { it.title.startsWith("Root boot") }.title)
        assertEquals(DeepLevel.INFO, level(f, "Hosts file"))
        assertEquals(DeepLevel.ATTENTION, level(f, "Unusual names"))
        assertTrue(f.none { "reboot" in it.detail })
    }

    @Test fun redBootIsAWarning() {
        assertEquals(DeepLevel.RISK, level(DeepChecks.read("VB=red\n"), "Verified boot"))
        assertEquals(DeepLevel.UNKNOWN, level(DeepChecks.read(""), "Verified boot"))
    }

    @Test fun noAnswer() {
        assertEquals(listOf(DeepLevel.UNKNOWN), DeepChecks.read(null).map { it.level })
    }

    @Test fun scriptOnlyReads() {
        val s = DeepChecks.SCRIPT
        assertTrue(s.contains("[ \"\$(id -u)\" = 0 ] || exit 1"))
        // Whole commands only: "-perm " must not count as rm.
        for (bad in listOf("rm", "mount", "setprop", "chmod", "chown", "dd", "reboot", "iptables", "resetprop", "magisk")) {
            assertFalse(Regex("(^|[\\s;|&(])$bad(\\s|$)", RegexOption.MULTILINE).containsMatchIn(s), "deep checks must not run $bad")
        }
        assertFalse(Regex("(?<![0-9])>\\s*/|>\\s*/(?!dev/null)").containsMatchIn(s), "deep checks must not write files")
    }
}
