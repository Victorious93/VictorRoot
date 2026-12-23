package com.victorious.victorroot

import java.io.File
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class IdentityTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)
    private val apk = SigningIdentity("app.test", 10L, setOf(a, b))
    private val installed = InstalledIdentity(apk, 10234, false)

    @Test fun versionAndSignerOrderDoNotInvalidateIdentity() {
        val next = installed.copy(apk = apk.copy(version = 11, signers = setOf(b, a)))
        assertEquals(IdentityState.SAME, compareIdentity(next, installed.record()))
        assertEquals(UpdateReview.HIGHER, compareUpdate(apk, next.apk))
    }

    @Test fun detectsChangedIdentifiersAndUnavailablePackages() {
        val saved = installed.record()
        for (item in listOf(installed.copy(uid = 101234),
            installed.copy(apk = apk.copy(pkg = "another")),
            installed.copy(apk = apk.copy(signers = setOf(b))))) {
            assertEquals(IdentityState.CHANGED, compareIdentity(item, saved))
        }
        assertEquals(IdentityState.SHARED, compareIdentity(installed.copy(shared = true), null))
        assertEquals(IdentityState.UNKNOWN, compareIdentity(null, saved))
        assertEquals(IdentityState.NEW, compareIdentity(installed, null))
    }

    @Test fun updateChecksFullSignerSetBeforeVersion() {
        assertEquals(UpdateReview.OTHER, compareUpdate(apk, apk.copy(pkg = "other")))
        assertEquals(UpdateReview.SIGNERS, compareUpdate(apk, apk.copy(signers = setOf(b), version = 20)))
        assertEquals(UpdateReview.LOWER, compareUpdate(apk, apk.copy(version = 9)))
        assertEquals(UpdateReview.EQUAL, compareUpdate(apk, apk))
        assertThrows(IllegalArgumentException::class.java) { apk.copy(signers = emptySet()) }
        assertThrows(IllegalArgumentException::class.java) { apk.copy(signers = setOf("unknown")) }
    }

    @Test fun tempFilesRemovedAfterSuccessAndFailure(@TempDir dir: File) {
        assertEquals("sample", withTemporaryApk(dir, "sample".byteInputStream()) { it.readText() })
        assertThrows(IllegalStateException::class.java) {
            withTemporaryApk<Unit>(dir, "sample".byteInputStream()) { error("bad archive") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            withTemporaryApk(dir, byteArrayOf().inputStream()) { it.length() }
        }
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun digestFormatIsStable() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            fingerprint("abc".toByteArray()))
    }
}
