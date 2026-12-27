package com.victorious.victorroot

import java.io.IOException
import java.util.concurrent.TimeUnit

// Only fixed commands. Never evaluate module files or interpolate names into commands.
internal const val MODULE_SCAN = """
[ "$(/system/bin/id -u)" = 0 ] || exit 1
cd /data/adb/modules || exit 1
[ -r . ] && [ -x . ] || exit 1
printf 'BEGIN\n'
count=0
for dir in ./*; do
    [ -d "${'$'}dir" ] && [ ! -L "${'$'}dir" ] || continue
    if [ "${'$'}count" -ge 32 ]; then printf 'MORE\n'; exit 0; fi
    count=$((count + 1))
    id=${'$'}{dir#./}
    case "${'$'}id" in
        ''|*[!a-zA-Z0-9_.-]*) printf 'SKIP\n'; continue ;;
    esac
    if [ "${'$'}{#id}" -gt 64 ] || [ ! -x "${'$'}dir" ]; then printf 'SKIP\n'; continue; fi
    state=present
    if [ -f "${'$'}dir/remove" ]; then state=removal
    elif [ -f "${'$'}dir/disable" ]; then state=disabled
    fi
    printf '%s:%s\n' "${'$'}state" "${'$'}id"
done
printf 'END\n'
"""

internal data class ModuleList(val rows: List<String>, val incomplete: Boolean, val vectorFolder: String = "Unknown")

internal fun parseModules(output: String): ModuleList? {
    val lines = output.removeSuffix("\n").split('\n')
    if (lines.size < 2 || lines.first() != "BEGIN" || lines.last() !in listOf("END", "MORE")) return null
    val rows = mutableListOf<String>()
    var vectorMarker: String? = null
    var incomplete = lines.last() == "MORE"
    val entry = Regex("(present|disabled|removal):([a-zA-Z0-9_.-]{1,64})")
    for (line in lines.drop(1).dropLast(1)) {
        if (line == "SKIP") {
            incomplete = true
            continue
        }
        val match = entry.matchEntire(line) ?: return null
        val (state, id) = match.destructured
        if (id == "." || id == ".." || rows.size >= 32) return null
        if (id == "zygisk_vector") {
            vectorMarker = if (vectorMarker != null) "Conflicting entries" else when (state) {
                "disabled" -> "Disable marker"
                "removal" -> "Removal pending"
                else -> "Present"
            }
        }
        rows += id + when (state) {
            "disabled" -> " · Disable marker"
            "removal" -> " · Removal pending"
            else -> " · Present"
        }
    }
    return ModuleList(rows, incomplete, vectorMarker ?: if (incomplete) "Unknown (partial scan)" else "Not listed")
}

private fun probe(timeout: Long, limit: Int, start: () -> Process): String? {
    val process = try {
        start()
    } catch (_: IOException) {
        return null
    } catch (_: SecurityException) {
        return null
    }
    try {
        process.outputStream.close()
        if (!process.waitFor(timeout, TimeUnit.SECONDS) || process.exitValue() != 0) return null
        val input = process.inputStream
        val size = input.available()
        if (size !in 1..limit) return null
        val bytes = ByteArray(size)
        if (input.read(bytes) != size) return null
        return bytes.decodeToString()
    } catch (_: IOException) {
        return null
    } finally {
        if (process.isAlive) process.destroyForcibly()
        listOf(process.inputStream, process.errorStream, process.outputStream).forEach {
            try { it.close() } catch (_: IOException) { /* already closed */ }
        }
    }
}

internal fun scanModules(start: () -> Process = {
    ProcessBuilder("su", "-c", MODULE_SCAN).redirectErrorStream(true).start()
}): ModuleList? = probe(20, 4096, start)?.let(::parseModules)

internal fun selinuxMode(start: () -> Process = {
    ProcessBuilder("/system/bin/getenforce").redirectErrorStream(true).start()
}): String? = probe(2, 64, start)?.trim()?.takeIf {
    it == "Enforcing" || it == "Permissive" || it == "Disabled"
}

internal enum class ClientFamily(val label: String) {
    MAGISK("MagiskSU"),
    KERNEL("KernelSU family · includes KernelSU Next"),
    APATCH("APatch"),
    UNKNOWN("Unrecognized version response"),
    UNAVAILABLE("Version check unavailable")
}

// The executable self-identifies. Never turn a version string into an access decision.
internal fun clientFamily(response: String?): ClientFamily {
    if (response == null) return ClientFamily.UNAVAILABLE
    val line = response.removeSuffix("\n").removeSuffix("\r")
    if (!Regex("[A-Za-z0-9._+() -]{1,96}:(MAGISKSU|KernelSU|APatch)").matches(line) ||
        line.substringBefore(':').isBlank()) return ClientFamily.UNKNOWN
    return when (line.substringAfter(':')) {
        "MAGISKSU" -> ClientFamily.MAGISK
        "KernelSU" -> ClientFamily.KERNEL
        "APatch" -> ClientFamily.APATCH
        else -> ClientFamily.UNKNOWN
    }
}

internal fun checkClient(start: () -> Process = {
    ProcessBuilder("su", "-v").redirectErrorStream(true).start()
}): ClientFamily = inspectClient(start).family

internal enum class BootField(val key: String, val values: Map<String, String>) {
    LOCK("ro.boot.flash.locked", mapOf("1" to "Locked", "0" to "Unlocked")),
    VERIFIED("ro.boot.verifiedbootstate", mapOf(
        "green" to "Green", "yellow" to "Yellow", "orange" to "Orange", "red" to "Red"
    )),
    SLOT("ro.boot.slot_suffix", mapOf("_a" to "A", "_b" to "B"));

    fun decode(value: String?): String? = value?.trim()?.let { values[it] }

    fun read(): String? = decode(probe(1, 32) {
        ProcessBuilder("/system/bin/getprop", key).redirectErrorStream(true).start()
    })
}

// Only show a numeric version from an already recognized family. Never display arbitrary output.
internal data class ClientReport(val family: ClientFamily, val version: String?)

internal fun clientReport(raw: String?): ClientReport {
    val family = clientFamily(raw)
    val version = when (family) {
        ClientFamily.UNAVAILABLE, ClientFamily.UNKNOWN -> null
        else -> raw?.substringBefore(':')?.takeIf {
            Regex("""[0-9]{1,8}(?:\.[0-9]{1,8}){0,3}""").matches(it)
        }
    }
    return ClientReport(family, version)
}

internal fun inspectClient(start: () -> Process = {
    ProcessBuilder("su", "-v").redirectErrorStream(true).start()
}): ClientReport = clientReport(probe(5, 128, start))
