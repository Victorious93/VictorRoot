package com.victorious.victorroot

internal enum class ReferenceCheck(val permitsPreview: Boolean, val explanation: String) {
    EMPTY(true, "No reference supplied. Only the private copy was checked."),
    INVALID(false, "Enter exactly 64 hexadecimal characters for the original raw image."),
    MATCH(true, "The original matches the supplied digest. Its publisher and build remain unverified."),
    MISMATCH(false, "Digest mismatch. Check the ROM build and partition before continuing.")
}

internal fun checkReference(input: String, actual: String): ReferenceCheck {
    val value = input.trim()
    return when {
        value.isEmpty() -> ReferenceCheck.EMPTY
        !value.matches(Regex("[a-fA-F0-9]{64}")) -> ReferenceCheck.INVALID
        value.equals(actual, ignoreCase = true) -> ReferenceCheck.MATCH
        else -> ReferenceCheck.MISMATCH
    }
}

// Estimate only. Unpacked contents and the selected document provider can need more space.
internal fun estimatedWorkspace(size: Long): Long {
    require(size in 1L..(512L * 1024 * 1024))
    return size * 6 + 128L * 1024 * 1024
}

internal fun checkWorkspace(size: Long, available: Long) {
    val estimate = estimatedWorkspace(size)
    if (available <= 0L) throw PatchProblem("Cannot determine private storage space.")
    if (available < estimate) {
        val mib = 1024L * 1024
        throw PatchProblem("Low storage. Allow at least ${(estimate + mib - 1) / mib} MiB free for temporary files.")
    }
}
