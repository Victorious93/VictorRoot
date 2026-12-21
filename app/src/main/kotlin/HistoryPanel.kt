package com.victorious.victorroot

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

@Composable
internal fun HistoryPanel(current: Snapshot?, modules: Boolean) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val label = if (modules) "module" else "health"
    var saved by remember { mutableStateOf(emptyList<Snapshot>()) }
    var selected by remember { mutableStateOf<Snapshot?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    fun stamp(item: Snapshot) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
        .format(Date(item.time))

    suspend fun update(action: (File) -> List<Snapshot>) {
        busy = true
        try {
            saved = withContext(Dispatchers.IO) {
                action(File(context.noBackupFilesDir, "$label-history"))
            }
            selected = selected?.takeIf { it in saved } ?: saved.firstOrNull()
            error = false
        } catch (e: Exception) {
            if (e !is IOException && e !is SecurityException && e !is IllegalArgumentException) throw e
            error = true
            selected = null
        } finally {
            busy = false
        }
    }
    LaunchedEffect(Unit) { update(History::read) }

    Text("Saved $label scans", style = MaterialTheme.typography.titleMedium)
    Text(if (modules) "Save folder names and markers on this device. Only complete scans can be compared."
        else "Save readings, kernel and security patch on this device.")
    Text("Keeps the last five scans you save. Saving never requests root.")
    if (error) Text("Could not access this history. Retry or clear the saved scans.")
    if (current != null) {
        Text("Current scan · ${stamp(current)}")
        OutlinedButton(enabled = !busy && !error && saved.firstOrNull() != current,
            onClick = { scope.launch { update { History.save(it, current) } } }) {
            Text("Save $label scan")
        }
    }
    val baseline = selected
    if (!error && saved.isNotEmpty()) {
        Text("Select a baseline")
        saved.forEach { item ->
            TextButton(enabled = !busy, onClick = { selected = item }) {
                Text((if (baseline == item) "Selected · " else "") + stamp(item))
            }
        }
        if (baseline != null) {
            if (current == null || baseline == current) {
                if (baseline.values.isEmpty()) Text("No folders listed")
                baseline.values.forEach { (key, value) -> Text("$key · $value") }
            } else {
                Text("Baseline → current", style = MaterialTheme.typography.labelLarge)
                val changes = compareScans(baseline, current, modules)
                if (changes.isEmpty()) Text("No differences detected")
                changes.forEach { Text(it) }
            }
        }
    }
    if (error) TextButton(enabled = !busy, onClick = { scope.launch { update(History::read) } }) { Text("Retry") }
    if (saved.isNotEmpty() || error) {
        TextButton(enabled = !busy, onClick = { confirm = true }) { Text("Clear $label history") }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete all saved $label scans?") },
        text = { Text("This cannot be undone. The current scan will remain visible.") },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                scope.launch { update(History::clear) }
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}
