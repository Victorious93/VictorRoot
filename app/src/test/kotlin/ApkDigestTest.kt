// Victorious <Victorious93@users.noreply.github.com>
package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ApkDigestTest {
    private val known = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test fun hashesBytesBeforeInspection(@TempDir dir: File) {
        val (content, digest) = inspectApkBytes(dir, "abc".byteInputStream()) { it.readText() }
        assertEquals("abc", content)
        assertEquals(known, digest)
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun comparesWholeDigestOnly() {
        assertTrue(apkDigestStatus(" " + known.uppercase() + "\n", known).contains("matches"))
        assertTrue(apkDigestStatus("0".repeat(64), known).contains("mismatch"))
        for (bad in listOf(known.drop(1), known + "a", "g".repeat(64), known + " file.apk")) {
            assertTrue(apkDigestStatus(bad, known).contains("64"))
        }
        assertTrue(apkDigestStatus("", known).startsWith("No expected"))
    }
}
