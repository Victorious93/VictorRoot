package com.victorious.victorroot

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import java.util.Date

// One row per kind of evidence, so manager visibility, actual privilege and the client's
// self-report are never merged into a single "rooted" verdict. Observations stay in memory:
// they end with the app process, which includes every reboot.
internal enum class EvidenceKind(val label: String, val source: String?) {
    MANAGER("Manager apps", "Package scan"),
    PRIVILEGE("Actual privilege", "Check root access · su -c id -u"),
    CLIENT("Superuser client", "Check client and version · su -v"),
    MODULES("Module folders", "Scan modules with root"),
    ZYGISK("Zygisk activity", null),
    FRAMEWORK("Framework activation", null)
}

internal data class Observation(val value: String, val at: Long, val managers: Set<String>)

internal enum class EvidenceState(val label: String) { OBSERVED("Observed"), STALE("Stale"), UNKNOWN("Unknown") }

internal data class EvidenceRow(val kind: EvidenceKind, val state: EvidenceState, val detail: String)

private val rootManagerNames = setOf("Magisk", "KernelSU", "KernelSU Next", "APatch", "SukiSU Nova")

internal fun visibleRootManagers(managers: Map<Manager, Status>?): Set<String>? =
    managers?.filter { (manager, status) -> manager.name in rootManagerNames && status is Status.Visible }
        ?.keys?.map { it.name }?.toSet()

internal fun observe(log: Map<EvidenceKind, Observation>, kind: EvidenceKind, value: String,
                     at: Long, managers: Map<Manager, Status>?): Map<EvidenceKind, Observation> {
    require(kind.source != null && kind != EvidenceKind.MANAGER)
    return log + (kind to Observation(value, at, visibleRootManagers(managers) ?: emptySet()))
}

internal fun evidenceRows(log: Map<EvidenceKind, Observation>, managers: Map<Manager, Status>?, scanTime: Long?): List<EvidenceRow> {
    val now = visibleRootManagers(managers)
    return EvidenceKind.entries.map { kind ->
        val item = log[kind]
        when {
            kind.source == null -> EvidenceRow(kind, EvidenceState.UNKNOWN, "VictorRoot has no check for this yet.")
            kind == EvidenceKind.MANAGER -> if (now == null || scanTime == null) {
                EvidenceRow(kind, EvidenceState.UNKNOWN, "The package scan has not finished.")
            } else EvidenceRow(kind, EvidenceState.OBSERVED,
                (now.sorted().joinToString().ifEmpty { "No known root manager app visible" }) + " · ${Date(scanTime)}")
            item == null -> EvidenceRow(kind, EvidenceState.UNKNOWN, "Not checked since VictorRoot started.")
            now != null && now != item.managers -> EvidenceRow(kind, EvidenceState.STALE,
                "${item.value} · ${Date(item.at)}. Visible manager apps changed since, so check again.")
            else -> EvidenceRow(kind, EvidenceState.OBSERVED, "${item.value} · ${Date(item.at)}")
        }
    }
}

@Composable
internal fun EvidencePanel(log: Map<EvidenceKind, Observation>, managers: Map<Manager, Status>?, scanTime: Long?) {
    Text("Root evidence", style = MaterialTheme.typography.titleLarge)
    Text("Each kind of evidence is kept apart, with its source and time. A visible app does not prove privilege, and su's self-report does not identify the manager that granted it. Results stay in memory and clear when the app closes or the phone restarts.")
    evidenceRows(log, managers, scanTime).forEach { row ->
        Text("${row.kind.label} · ${row.state.label}", fontWeight = FontWeight.Medium)
        row.kind.source?.let { Text("Source · $it") }
        Text(row.detail)
    }
}
