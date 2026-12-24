package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DiagnosticGuardTest {
    private val pkg = "example.manager"
    private val apk = SigningIdentity(pkg, 1, setOf("a".repeat(64), "b".repeat(64)))
    private val installed = InstalledIdentity(apk, 12345, false)
    private val saved = installed.record()

    @Test fun acceptsSameIdentityAfterVersionChange() {
        assertTrue(matchesReference(pkg, saved, installed.copy(apk = apk.copy(version = 2))))
    }

    @Test fun requiresExactPackageUidAndSignerSet() {
        assertFalse(matchesReference("example.other", saved, installed))
        assertFalse(matchesReference(pkg, saved, installed.copy(uid = 12346)))
        assertFalse(matchesReference(pkg, saved, installed.copy(apk = apk.copy(signers = setOf("a".repeat(64))))))
    }

    @Test fun missingMalformedAndSharedFailClosed() {
        assertFalse(matchesReference(pkg, null, installed))
        assertFalse(matchesReference(pkg, "damaged", installed))
        assertFalse(matchesReference(pkg, saved, null))
        val shared = installed.copy(shared = true)
        assertFalse(matchesReference(pkg, shared.record(), shared))
    }
}
