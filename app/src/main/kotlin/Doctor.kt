package com.victorious.victorroot

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Date

// Readiness findings built only from what the dashboard already observed and two
// private files. Each finding is an observation with a suggested next step. Nothing
// here requests root, changes settings or applies a fix.
internal enum class Level(val label: String) {
    ATTENTION("Needs attention"),
    BLOCKED("Check blocked"),
    UNKNOWN("Unknown"),
    CLEAR("No issue seen")
}

internal data class Finding(val area: String, val level: Level, val observation: String, val next: String? = null)

// Null means the file could not be read. Otherwise the newest saved time, or null inside for none.
internal data class RecoveryFiles(val originals: Int?, val checkpoints: Int?, val newestCheckpoint: Long?)

private val rootManagers = setOf("Magisk", "KernelSU", "KernelSU Next", "APatch", "SukiSU Nova")

internal fun providerFinding(managers: Map<Manager, Status>?): Finding {
    if (managers == null) return Finding("Root provider", Level.UNKNOWN, "The manager scan has not finished.")
    val root = managers.filterKeys { it.name in rootManagers }
    val blocked = root.filterValues { it == Status.Restricted }.keys.map { it.name }
    val visible = root.filterValues { it is Status.Visible }.keys.map { it.name }
    return when {
        visible.size > 1 -> Finding("Root provider", Level.ATTENTION,
            "More than one root manager app is visible: ${visible.joinToString()}.",
            "Leftover apps from an earlier provider are common. Confirm which provider your boot image uses before changing modules.")
        blocked.isNotEmpty() -> Finding("Root provider", Level.BLOCKED,
            "Android blocked the package check for ${blocked.joinToString()}.",
            "This says nothing about whether root works. Use Check root access if you expect it.")
        visible.isEmpty() -> Finding("Root provider", Level.UNKNOWN,
            "No known root manager app is visible. It may be hidden, renamed or not installed.",
            "Use Check root access if you expect root.")
        else -> Finding("Root provider", Level.CLEAR,
            "${visible.single()} is visible. That does not confirm root works.")
    }
}

private fun readingFinding(area: String, reading: Reading?, problems: Map<Signal, String>, clear: Set<Signal>): Finding = when {
    reading == null -> Finding(area, Level.UNKNOWN, "No reading yet.")
    reading.value == "Access blocked" -> Finding(area, Level.BLOCKED, "Android denied this reading.")
    reading.signal in problems -> Finding(area, Level.ATTENTION, reading.signal.label + ".", problems.getValue(reading.signal))
    reading.signal in clear -> Finding(area, Level.CLEAR, reading.signal.label + ".")
    else -> Finding(area, Level.UNKNOWN, "Unavailable on this device or build.")
}

internal fun recoveryFindings(files: RecoveryFiles?): List<Finding> {
    if (files == null) return listOf(Finding("Recovery readiness", Level.UNKNOWN, "Checking saved files…"))
    val image = when (val count = files.originals) {
        null -> Finding("Original boot image", Level.UNKNOWN, "The installer's private folder could not be read.")
        0 -> Finding("Original boot image", Level.ATTENTION, "No private copy of an unmodified boot image is saved.",
            "Before any root change, keep the original image from your exact build in Root installer, and a second copy off the phone.")
        else -> Finding("Original boot image", Level.CLEAR,
            "$count private original image ${if (count == 1) "copy is" else "copies are"} saved.",
            "Recheck a copy in Root installer before relying on it. A private copy is lost if app data is cleared.")
    }
    val checkpoint = when {
        files.checkpoints == null -> Finding("Module checkpoint", Level.UNKNOWN, "The checkpoint file could not be read.",
            "Clear checkpoints in Modules to start again.")
        files.checkpoints == 0 -> Finding("Module checkpoint", Level.ATTENTION, "No stable module checkpoint is saved.",
            "After a stable boot, run a module scan and mark it stable, then export it.")
        else -> Finding("Module checkpoint", Level.CLEAR,
            "Newest stable checkpoint · ${files.newestCheckpoint?.let { Date(it) } ?: "unknown time"}.")
    }
    return listOf(image, checkpoint)
}

internal fun doctorFindings(managers: Map<Manager, Status>?, health: List<Reading>?, files: RecoveryFiles?): List<Finding> {
    fun reading(label: String) = health?.firstOrNull { it.label == label }
    val list = listOf(providerFinding(managers)) + recoveryFindings(files) + listOf(
        readingFinding("Storage", reading("App storage volume"),
            mapOf(Signal.TIGHT to "Image import and OTA extraction need room for two partition images."), setOf(Signal.SPACE)),
        readingFinding("Battery", reading("Battery"),
            mapOf(Signal.LOW to "Charge before image work or any device test that may need a reboot.",
                Signal.POWER to "Wait for more charge before image work or a device test."), setOf(Signal.ABOVE)),
        readingFinding("Thermal stress", reading("Thermal stress"),
            mapOf(Signal.HOT to "Let the phone cool before long tasks.",
                Signal.WARM to "Watch thermal stress during long tasks."), setOf(Signal.NONE)),
        readingFinding("SELinux", reading("SELinux"),
            mapOf(Signal.PERMISSIVE to "Check whether this mode is expected for your ROM build.",
                Signal.DISABLED to "Review the SELinux configuration with your ROM maintainer."), setOf(Signal.ENFORCING))
    )
    return list.sortedBy { it.level.ordinal }
}

internal fun readRecoveryFiles(installer: File, checkpoints: File): RecoveryFiles {
    val originals = installer.takeIf { it.exists() }?.let { dir ->
        dir.listFiles()?.count { it.name.matches(Regex("stock-[0-9a-f]{64}\\.img")) }
    } ?: if (installer.exists()) null else 0
    val saved = try {
        History.read(checkpoints)
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    return RecoveryFiles(originals, saved?.size, saved?.firstOrNull()?.time)
}

@Composable
internal fun DoctorPanel(managers: Map<Manager, Status>?, health: List<Reading>?, scanTime: Long?) {
    val context = LocalContext.current
    var files by remember { mutableStateOf<RecoveryFiles?>(null) }
    LaunchedEffect(scanTime) {
        files = withContext(Dispatchers.IO) {
            readRecoveryFiles(File(context.noBackupFilesDir, "installer"), File(context.filesDir, "module-checkpoints.bin"))
        }
    }
    val findings = remember(managers, health, files) { doctorFindings(managers, health, files) }
    Text("Readiness check", style = MaterialTheme.typography.titleLarge)
    Text("Observations from this scan and saved files, most pressing first. Nothing is fixed automatically and no root request is made. Blocked or unknown is not the same as a failure.")
    findings.forEach { item ->
        Text("${item.area} · ${item.level.label}", fontWeight = FontWeight.Medium)
        Text(item.observation)
        item.next?.let { Text(it) }
    }
}
