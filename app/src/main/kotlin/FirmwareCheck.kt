package com.victorious.victorroot

internal data class PhoneBuild(val device: String, val fingerprint: String, val incremental: String)

internal enum class BuildCheck(val summary: String) {
    MATCH("The OTA lists this device, fingerprint and incremental build."),
    DEVICE("The OTA device list differs from this phone."),
    FINGERPRINT("The OTA target fingerprint differs from this phone."),
    INCREMENTAL("The OTA incremental build differs from this phone."),
    UNKNOWN("Build comparison unavailable. The phone or package lacks usable build fields."),
    INVALID("The OTA build fields are malformed or ambiguous.")
}

// Only the three comparison fields are used. Never render archive text or persist phone identifiers.
internal fun compareBuild(phone: PhoneBuild, metadata: ByteArray?): BuildCheck {
    if (metadata == null) return BuildCheck.UNKNOWN
    if (metadata.size > 65536) return BuildCheck.INVALID
    val text = try {
        metadata.decodeToString(throwOnInvalidSequence = true)
    } catch (_: java.nio.charset.CharacterCodingException) {
        return BuildCheck.INVALID
    }
    val checks = listOf(
        Triple("pre-device", phone.device, BuildCheck.DEVICE),
        Triple("post-build", phone.fingerprint, BuildCheck.FINGERPRINT),
        Triple("post-build-incremental", phone.incremental, BuildCheck.INCREMENTAL)
    )
    val entries = mutableMapOf<String, Set<String>>()
    for (line in text.lineSequence()) {
        val key = line.substringBefore('=')
        if (checks.none { it.first == key.trim() }) continue
        if (key != key.trim() || key in entries || '=' !in line) return BuildCheck.INVALID
        val value = line.substringAfter('=')
        if (value.length !in 1..8192 || value.any { it.code !in 33..126 }) return BuildCheck.INVALID
        val choices = value.split('|')
        if (choices.any { it.isEmpty() } || choices.size > 64) return BuildCheck.INVALID
        entries[key] = choices.toSet()
    }
    var complete = true
    for ((key, actual, mismatch) in checks) {
        val candidates = entries[key]
        if (actual.isBlank() || actual.equals("unknown", true) || candidates == null) complete = false
        else if (actual !in candidates) return mismatch
    }
    return if (complete) BuildCheck.MATCH else BuildCheck.UNKNOWN
}
