package com.victorious.victorroot

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ClientPanel(log: ActivityLog, onReport: (ClientReport) -> Unit = {}) {
    var report by remember { mutableStateOf<ClientReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Text("Superuser client", style = MaterialTheme.typography.titleLarge)
    Text("Runs su -v only when tapped. A provider may prompt. Its self-reported name cannot prove access or identify the manager that granted it.")
    OutlinedButton(enabled = !busy, onClick = {
        if (!busy) {
            report = null
            busy = true
            log.record(Event.VERSION_REQUEST)
            scope.launch {
                try {
                    val observed = runInterruptible(Dispatchers.IO) { inspectClient() }
                    report = observed
                    onReport(observed)
                    log.record(when (observed.family) {
                        ClientFamily.UNAVAILABLE, ClientFamily.UNKNOWN -> Event.VERSION_UNKNOWN
                        else -> Event.VERSION_MATCH
                    })
                } finally {
                    busy = false
                }
            }
        }
    }) { Text(if (busy) "Checking…" else "Check client and version") }
    report?.let {
        Text("Last result · ${it.family.label}")
        Text("Numeric client version · ${it.version ?: "Unavailable"}")
    }
}

@Composable
internal fun ActivityPanel(log: ActivityLog) {
    var confirm by remember { mutableStateOf<Boolean?>(null) }
    var expanded by remember { mutableStateOf(false) }
    Text("Local activity", style = MaterialTheme.typography.titleLarge)
    Text("Optional. Stores up to 40 timestamps and event labels on this phone. A request does not prove completion. Turning logging off erases the log.")
    OutlinedButton(onClick = { if (log.enabled) confirm = true else log.toggle() }) {
        Text(if (log.enabled) "Turn off and erase" else "Enable activity log")
    }
    if (log.enabled) {
        val records = log.entries
        if (records.isEmpty()) Text("No activity recorded yet.")
        val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
        Column {
            records.take(if (expanded) MAX_EVENTS else 3).forEach {
                Text("${format.format(Date(it.time))} · ${it.event.title}")
            }
        }
        if (records.size > 3) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Show less" else "Show all (${records.size})")
        }
        if (records.isNotEmpty()) TextButton(onClick = { confirm = false; expanded = false }) {
            Text("Clear log")
        }
    }
    if (confirm != null) AlertDialog(
        onDismissRequest = { confirm = null },
        title = { Text(if (confirm == true) "Turn off logging and erase activity?" else "Erase activity and keep logging?") },
        text = { Text("Saved health and module snapshots will stay on this phone.") },
        confirmButton = {
            TextButton(onClick = { if (confirm == true) log.toggle() else log.clear(); confirm = null }) { Text("Erase") }
        },
        dismissButton = {
            TextButton(onClick = { confirm = null }) { Text("Cancel") }
        }
    )
}
