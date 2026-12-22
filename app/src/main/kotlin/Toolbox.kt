package com.victorious.victorroot

import java.io.IOException
import java.io.InterruptedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes

internal val utilityGuide = linkedMapOf(
    "busybox" to "A collection of Unix commands in one executable.",
    "toybox" to "Android command suite. Several utility names can point to it.",
    "sh" to "Interprets shell scripts.",
    "su" to "Requests another user identity. A visible file cannot prove root access.",
    "id" to "Shows user and group identities.",
    "getprop" to "Reads Android system properties.",
    "getenforce" to "Reports the current SELinux enforcement mode.",
    "logcat" to "Reads Android logs subject to access controls.",
    "ls" to "Lists files and permissions.",
    "stat" to "Describes a file and its metadata.",
    "readlink" to "Reads symbolic link targets.",
    "realpath" to "Resolves a path to its canonical location.",
    "find" to "Searches directories by file attributes.",
    "grep" to "Finds matching lines in text.",
    "sed" to "Transforms lines of text.",
    "awk" to "Processes records and fields.",
    "df" to "Reports filesystem space.",
    "du" to "Estimates disk usage.",
    "sha256sum" to "Calculates file checksums.",
    "tar" to "Packs or unpacks archives.",
    "unzip" to "Reads ZIP archives.",
    "gzip" to "Compresses or decompresses gzip streams."
)

internal enum class UtilityState { EXECUTABLE, BLOCKED, BROKEN, UNKNOWN }
internal data class UtilityHit(val path: String, val state: UtilityState, val target: String?, val onPath: Boolean)
internal data class UtilityRow(val name: String, val hits: List<UtilityHit>) {
    val visible = hits.filter { it.state == UtilityState.EXECUTABLE }
    val candidates = visible.filter { it.onPath }
    val conflict = candidates.map { it.target ?: it.path }.distinct().size > 1
}
internal data class ToolboxReport(val rows: List<UtilityRow>, val findings: List<String>, val folders: List<String>)

private fun inspectUtility(path: String, onPath: Boolean): UtilityHit? {
    val file = Paths.get(path)
    var link = false
    return try {
        val attr = Files.readAttributes(file, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        link = attr.isSymbolicLink
        val target = file.toRealPath()
        val usable = Files.isRegularFile(target) && Files.isExecutable(target)
        UtilityHit(path, if (usable) UtilityState.EXECUTABLE else UtilityState.BLOCKED, target.toString(), onPath)
    } catch (_: NoSuchFileException) {
        if (link) UtilityHit(path, UtilityState.BROKEN, null, onPath) else null
    } catch (_: IOException) {
        UtilityHit(path, UtilityState.UNKNOWN, null, onPath)
    } catch (_: SecurityException) {
        UtilityHit(path, UtilityState.UNKNOWN, null, onPath)
    }
}

internal fun scanToolbox(path: String?, additional: List<String> = listOf("/system/bin", "/system/xbin", "/vendor/bin")): ToolboxReport {
    val findings = linkedSetOf<String>()
    val directories = linkedSetOf<String>()
    if (path == null) findings += "PATH unavailable. Only standard folders were checked."
    val entries = path?.split(':', limit = 33).orEmpty()
    if (entries.size > 32) findings += "Partial scan. Only the first 32 PATH entries were checked."
    for (raw in entries.take(32)) {
        if (!raw.startsWith('/') || raw.length > 512 || raw.any { it.isISOControl() }) {
            findings += "Skipped an empty, relative or invalid PATH entry. Review the environment before relying on command order."
            continue
        }
        val folder = raw.trimEnd('/').ifEmpty { "/" }
        if (!directories.add(folder)) findings += "Repeated PATH entry · $folder"
    }
    val folders = (directories + additional).filter { folder ->
        try {
            val dir = Paths.get(folder)
            if (!Files.readAttributes(dir, BasicFileAttributes::class.java).isDirectory || !Files.isExecutable(dir)) {
                findings += "Cannot search $folder. Results may be incomplete."
                false
            } else true
        } catch (_: NoSuchFileException) {
            if (folder in directories) findings += "PATH folder missing · $folder"
            false
        } catch (_: IOException) {
            findings += "Cannot inspect $folder. Results may be incomplete."
            false
        } catch (_: SecurityException) {
            findings += "Access denied · $folder"
            false
        }
    }
    val rows = utilityGuide.keys.map { name ->
        val hits = folders.mapNotNull { folder ->
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            inspectUtility(Paths.get(folder, name).toString(), folder in directories)
        }
        val row = UtilityRow(name, hits)
        if (row.conflict) findings += "$name has different PATH targets. First visible executable · " + row.candidates.first().path
        for (hit in hits) when (hit.state) {
            UtilityState.BROKEN -> findings += "Broken link · " + hit.path
            UtilityState.BLOCKED -> findings += "Unavailable as an executable · " + hit.path
            UtilityState.UNKNOWN -> findings += "Could not resolve · " + hit.path
            else -> Unit
        }
        row
    }
    return ToolboxReport(rows, findings.toList(), folders)
}
