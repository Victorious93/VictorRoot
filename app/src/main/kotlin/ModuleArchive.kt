package com.victorious.victorroot

import java.io.*
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipException
import java.util.zip.ZipFile

internal data class ModuleArchive(
    val id: String, val name: String, val version: String, val author: String,
    val entries: Int, val features: List<String>, val sha256: String, val paths: List<String>,
    val webPreview: WebPreview? = null,
    val versionCode: Long? = null,
    // Non-directory entry name to SHA-256 of its inflated bytes. Only meaningful when filesComplete.
    val files: Map<String, String> = emptyMap(),
    val filesComplete: Boolean = false
) {
    fun comparison(scan: Snapshot?): String = when {
        scan == null -> "No complete module scan available."
        id in scan.values -> "Same ID in last scan · " + scan.values[id] + ". Verify the publisher before replacing it."
        else -> "ID absent from the last complete scan."
    }
}

private val featurePaths = linkedMapOf(
    "customize.sh" to "Install script",
    "META-INF/com/google/android/update-binary" to "Installer entry point",
    "post-fs-data.sh" to "Early boot script",
    "service.sh" to "Service script",
    "boot-completed.sh" to "Boot completion script",
    "post-mount.sh" to "Post-mount script",
    "action.sh" to "Action script",
    "uninstall.sh" to "Uninstall script",
    "sepolicy.rule" to "SELinux rules",
    "system.prop" to "System properties",
    "zygisk/" to "Zygisk files",
    "system/" to "System overlay files",
    "webroot/" to "Web interface"
)

private fun checkReading() {
    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

// Total inflated bytes hashed per archive. Past this, file comparison is reported as unavailable.
internal const val CONTENT_LIMIT = 256L * 1024 * 1024

// Hash every file entry so two releases can be compared by content. A size or CRC that
// disagrees with the ZIP directory means a damaged or inconsistent archive.
private fun digestEntries(zip: ZipFile, limit: Long): Pair<Map<String, String>, Boolean> {
    val result = HashMap<String, String>()
    val buf = ByteArray(32768)
    var total = 0L
    for (entry in zip.entries()) {
        checkReading()
        if (entry.isDirectory) continue
        if (entry.size < 0 || entry.size > limit - total) return result to false
        val digest = MessageDigest.getInstance("SHA-256")
        val crc = CRC32()
        var read = 0L
        zip.getInputStream(entry).use { input ->
            while (true) {
                checkReading()
                val count = input.read(buf)
                if (count < 0) break
                read += count
                if (read > entry.size) throw ZipException("Entry longer than listed")
                digest.update(buf, 0, count)
                crc.update(buf, 0, count)
            }
        }
        if (read != entry.size || crc.value != entry.crc) throw ZipException("Entry content mismatch")
        total += read
        result[entry.name] = digest.digest().hex()
    }
    return result to true
}

// Read metadata and a bounded static WebUI outline. No entry name is used as a filesystem path.
internal fun inspectArchive(dir: File, input: InputStream, contentLimit: Long = CONTENT_LIMIT): ModuleArchive {
    val temp = File.createTempFile("module-review-", ".zip", dir)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(32768)
        temp.outputStream().use { out ->
            var total = 0L
            while (true) {
                checkReading()
                val count = input.read(buf)
                if (count < 0) break
                total += count
                require(count > 0 && total <= 64L * 1024 * 1024)
                digest.update(buf, 0, count)
                out.write(buf, 0, count)
            }
        }
        return ZipFile(temp).use { zip ->
            require(zip.size() in 1..4096)
            val names = HashSet<String>()
            val seen = HashSet<String>()
            val features = linkedSetOf<String>()
            for (entry in zip.entries()) {
                checkReading()
                val path = entry.name
                val key = path.removeSuffix("/")
                require(path.length in 1..512 && '\\' !in path && ':' !in path)
                require(path.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() })
                require(key.split('/').none { it.isBlank() || it == "." || it == ".." })
                require(seen.add(key.lowercase()))
                names.add(path)
                if (!entry.isDirectory) {
                    when (path.lowercase().substringAfterLast('.', "")) {
                        "apk" -> features.add("Android packages")
                        "dex" -> features.add("DEX code")
                        "so" -> features.add("Native libraries")
                        "sh" -> features.add("Shell scripts")
                        "js", "mjs" -> features.add("JavaScript")
                    }
                    if (path == "webroot/config.mmrl.json") features.add("WebUI X configuration")
                    if (path == "webroot/index.html") features.add("WebUI start page")
                }
                for ((pattern, label) in featurePaths) {
                    if (path == pattern || (pattern.endsWith('/') && path.startsWith(pattern))) features.add(label)
                }
            }
            require("module.prop" in names)
            val entry = requireNotNull(zip.getEntry("module.prop"))
            require(entry.size in 1L..16384L)
            val data = ByteArray(entry.size.toInt())
            DataInputStream(zip.getInputStream(entry)).use {
                it.readFully(data)
                require(it.read() == -1)
            }
            require(CRC32().apply { update(data) }.value == entry.crc)
            val fields = mutableMapOf<String, String>()
            for (line in data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF").lineSequence()) {
                if (line.isBlank() || line.trimStart().startsWith("#")) continue
                require('=' in line)
                val key = line.substringBefore('=').trim()
                val value = line.substringAfter('=').trim()
                require(key.isNotEmpty() && fields.put(key, value) == null)
            }
            fun field(key: String): String {
                val value = fields[key] ?: return "Unspecified"
                require(value.length in 1..160 && value.none {
                    it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt()
                })
                return value
            }
            val id = requireNotNull(fields["id"])
            require(id.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")))
            val versionCode = fields["versionCode"]?.takeIf { it.matches(Regex("[0-9]{1,18}")) }?.toLong()
            val (files, complete) = digestEntries(zip, contentLimit)
            ModuleArchive(id, field("name"), field("version"), field("author"),
                names.size, features.sorted(), digest.digest().hex(), names.sorted(), readWebPreview(zip),
                versionCode, files, complete)
        }
    } finally {
        temp.delete()
    }
}
