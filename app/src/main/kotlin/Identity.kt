package com.victorious.victorroot

import java.io.File
import java.io.InputStream
import java.io.InterruptedIOException
import java.security.MessageDigest

internal data class SigningIdentity(val pkg: String, val version: Long, val signers: Set<String>) {
    init {
        require(pkg.isNotBlank() && version >= 0 && signers.isNotEmpty())
        require(signers.all { it.matches(Regex("[a-f0-9]{64}")) })
    }
}

internal data class InstalledIdentity(val apk: SigningIdentity, val uid: Int, val shared: Boolean) {
    init { require(uid >= 0) }
    fun record() = listOf(apk.pkg, uid.toString(), shared.toString(), apk.signers.sorted().joinToString(",")).joinToString("|")
}

internal fun fingerprint(bytes: ByteArray): String {
    require(bytes.isNotEmpty())
    return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

internal enum class IdentityState(val label: String) {
    UNKNOWN("App hidden, missing or identity unavailable"),
    NEW("No saved reference"),
    SAME("UID and current signers match the saved reference"),
    CHANGED("Identity differs. Review the UID and signing certificates before replacing the reference."),
    SHARED("Shared UID declared. This UID cannot establish a unique app identity.")
}

internal fun compareIdentity(current: InstalledIdentity?, saved: String?): IdentityState = when {
    current == null -> IdentityState.UNKNOWN
    saved != null && current.record() != saved -> IdentityState.CHANGED
    current.shared -> IdentityState.SHARED
    saved == null -> IdentityState.NEW
    else -> IdentityState.SAME
}

internal enum class UpdateReview(val label: String) {
    OTHER("Different package. This file cannot update VictorRoot."),
    SIGNERS("Different current signing certificates. Do not assume an in-place update. Signing rotation is not evaluated."),
    LOWER("The signing certificates match but the version code is older."),
    EQUAL("Same package, current signers and version code. The APK contents can still differ."),
    HIGHER("Same package and current signers, with a higher version code. Android still decides whether installation succeeds.")
}

internal fun compareUpdate(installed: SigningIdentity, file: SigningIdentity) = when {
    installed.pkg != file.pkg -> UpdateReview.OTHER
    installed.signers != file.signers -> UpdateReview.SIGNERS
    file.version < installed.version -> UpdateReview.LOWER
    file.version == installed.version -> UpdateReview.EQUAL
    else -> UpdateReview.HIGHER
}

internal fun <T> withTemporaryApk(dir: File, input: InputStream, inspect: (File) -> T): T {
    val temp = File.createTempFile("update-", ".apk", dir)
    try {
        temp.outputStream().use { out ->
            val buffer = ByteArray(65536)
            var total = 0L
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val n = input.read(buffer)
                if (n < 0) break
                require(n > 0 && total + n <= 128L * 1024 * 1024)
                out.write(buffer, 0, n)
                total += n
            }
            require(total > 0)
        }
        return inspect(temp)
    } finally {
        java.nio.file.Files.deleteIfExists(temp.toPath())
    }
}

internal fun matchesReference(pkg: String, saved: String?, current: InstalledIdentity?): Boolean =
    current != null && !current.shared && current.apk.pkg == pkg &&
        compareIdentity(current, saved) == IdentityState.SAME

// Digest the same bounded stream that is copied for PackageManager.
internal fun <T> inspectApkBytes(dir: File, input: InputStream, inspect: (File) -> T): Pair<T, String> {
    val digest = MessageDigest.getInstance("SHA-256")
    val result = withTemporaryApk(dir, java.security.DigestInputStream(input, digest), inspect)
    return result to digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun apkDigestStatus(expected: String, actual: String): String {
    val value = expected.trim()
    return when {
        value.isEmpty() -> "No expected file checksum supplied."
        !value.matches(Regex("[a-fA-F0-9]{64}")) -> "Enter exactly 64 hexadecimal characters."
        !value.equals(actual, ignoreCase = true) -> "File checksum mismatch. Do not install or sign this file."
        else -> "File checksum matches. Verify the source and signing certificate separately."
    }
}
