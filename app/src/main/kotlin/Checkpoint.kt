package com.victorious.victorroot

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date

internal fun reviewCandidates(base: Snapshot, current: Snapshot): List<String> =
    current.values.filter { (id, state) ->
        state == PRESENT && base.values[id] in listOf(null, DISABLED)
    }.keys.sorted()

@Composable
internal fun CheckpointPanel(current: Snapshot?, canPlan: Boolean, review: (ModulePlan) -> Unit) {
    var incoming by remember { mutableStateOf<Snapshot?>(null) }
    val context = LocalContext.current
    val resolver = context.contentResolver
    val file = File(context.filesDir, "module-checkpoints.bin")
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf<List<Snapshot>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }

    suspend fun refresh(action: () -> List<Snapshot>) {
        try {
            all = withContext(Dispatchers.IO) { action() }
            index = 0
            failed = false
        } catch (e: java.io.IOException) {
            failed = true
        } catch (e: IllegalArgumentException) {
            failed = true
        } finally {
            busy = false
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val chosen = all.getOrNull(index)
        if (uri == null || chosen == null || busy) return@rememberLauncherForActivityResult
        busy = true
        note = ""
        scope.launch {
            note = try {
                withContext(Dispatchers.IO) {
                    val bytes = encodeCheckpoint(chosen)
                    (resolver.openOutputStream(uri, "wt") ?: throw java.io.IOException()).use { it.write(bytes) }
                    val back = (resolver.openInputStream(uri) ?: throw java.io.IOException()).use { readBounded(it) }
                    if (!back.contentEquals(bytes) || decodeCheckpoint(back) != chosen) throw java.io.IOException()
                }
                "Exported and read back. Keep a copy off this phone."
            } catch (e: java.io.IOException) {
                "Export failed or could not be read back. The file may be incomplete. Delete it and try again."
            } catch (e: SecurityException) {
                "Export failed. The file location refused access."
            } catch (e: IllegalArgumentException) {
                "Export failed. The checkpoint holds an unexpected entry."
            } finally {
                busy = false
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy || failed) return@rememberLauncherForActivityResult
        busy = true
        note = ""
        scope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    decodeCheckpoint((resolver.openInputStream(uri) ?: throw java.io.IOException()).use { readBounded(it) })
                }
                if (snapshot in all) {
                    index = all.indexOf(snapshot)
                    note = "Already saved. Selected matching checkpoint."
                } else incoming = snapshot
            } catch (e: IllegalArgumentException) {
                note = "Not a VictorRoot checkpoint file, or it was edited. Nothing was imported."
            } catch (e: java.io.IOException) {
                note = "Could not read the file. Checkpoint files are at most 8 KiB."
            } catch (e: SecurityException) {
                note = "File access denied."
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(Unit) { refresh { History.read(file) } }
    Text("Recovery checkpoint", style = MaterialTheme.typography.titleMedium)
    Text("Save a complete scan after a stable boot. Up to five scans stay on this device separately from history. Export one to keep it after a reinstall. This cannot restore files or rescue a bootloop.")
    incoming?.let { candidate ->
        AlertDialog(onDismissRequest = { incoming = null },
            title = { Text("Save imported checkpoint?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("File dated ${Date(candidate.time)} · ${candidate.values.size} folders. Verify the device, ROM and provider. This file cannot prove a successful boot.")
                    if (all.size >= 5) Text("Saving removes the entry dated ${Date(all.last().time)}. Cancel to export it first.")
                    candidate.values.toSortedMap().forEach { (id, state) -> Text("$id · $state") }
                }
            },
            confirmButton = { TextButton(onClick = {
                incoming = null
                busy = true
                scope.launch {
                    refresh { History.save(file, candidate) }
                    note = if (failed) "Could not save checkpoint." else "Imported from a file."
                }
            }) { Text("Save checkpoint") } },
            dismissButton = { TextButton(onClick = { incoming = null }) { Text("Cancel") } })
    }
    val saved = all.getOrNull(index)
    when {
        busy -> Text("Updating checkpoint…")
        failed -> Text("Checkpoint unavailable. Clear checkpoints to start again.")
        saved == null -> Text("No checkpoint saved.")
        else -> {
            Text("Checkpoint · ${Date(saved.time)}" + if (all.size > 1) " · ${index + 1} of ${all.size}, last saved first" else "")
            if (all.size > 1) Row {
                TextButton(enabled = index > 0, onClick = { index-- }) { Text("Previous") }
                TextButton(enabled = index < all.size - 1, onClick = { index++ }) { Text("Next") }
            }
            if (current != null && current.time > saved.time) {
                val candidates = reviewCandidates(saved, current)
                Text("New or unmarked folders to review: " + candidates.joinToString().ifEmpty { "None" })
                Text("These markers cannot confirm a cause, version change or successful load.")
                compareScans(saved, current, true).forEach { Text(it) }
                if (canPlan && candidates.isNotEmpty()) {
                    Text("Verify the checkpoint source and module identity. Saving a plan does not disable a module.")
                    candidates.forEach { id ->
                        TextButton(onClick = {
                            val draft = checkpointDraft(saved, current, id, System.currentTimeMillis())
                            if (draft == null) note = "Run a fresh complete scan without pending removals first."
                            else { note = ""; review(draft) }
                        }) { Text("Review disable plan · $id") }
                    }
                }
            } else Text("Run a newer complete scan for comparison.")
        }
    }
    if (note.isNotEmpty()) Text(note)
    if (current != null && !failed && current !in all) {
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            note = ""
            scope.launch { refresh { History.save(file, current) } }
        }) { Text("Mark this scan as stable") }
    }
    if (saved != null && !failed) {
        TextButton(enabled = !busy, onClick = { exporter.launch("victorroot-checkpoint.txt") }) { Text("Export this checkpoint") }
    }
    if (!failed) {
        TextButton(enabled = !busy, onClick = { importer.launch(arrayOf("text/plain")) }) { Text("Import a checkpoint file") }
    }
    if (saved != null || failed) {
        TextButton(enabled = !busy, onClick = { clear = true }) { Text("Clear checkpoints") }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false },
        title = { Text("Delete all recovery checkpoints?") },
        text = { Text("Scan history, installed modules and exported files will stay unchanged.") },
        confirmButton = { TextButton(onClick = {
            clear = false
            busy = true
            note = ""
            scope.launch { refresh { History.clear(file) } }
        }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("Cancel") } })
}

internal data class ResourceGuide(val name: String, val purpose: String, val page: String)
private val guides = listOf(
    ResourceGuide("AshReXcue", "Bootloop recovery and startup logs", "root-management"),
    ResourceGuide("YetAnotherBootloopProtector", "Boot and SystemUI failures", "root-management"),
    ResourceGuide("MMRL", "Module repositories and updates", "root-management"),
    ResourceGuide("WebUI X Portable", "Module interfaces and debugging", "root-management"),
    ResourceGuide("App Manager", "Package inspection", "system"),
    ResourceGuide("Buge App Manager", "Shizuku and package permissions", "system"),
    ResourceGuide("DataBackup", "Multi-user app data backups", "backup"),
    ResourceGuide("Neo Backup", "App backup and restoration", "backup")
)

internal fun findGuides(query: String) = guides.filter {
    (it.name + " " + it.purpose).contains(query.trim(), ignoreCase = true)
}

@Composable
internal fun DiscoverPanel() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var unavailable by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Discover", style = MaterialTheme.typography.titleLarge)
        Text("Offline references from Awesome Android Root. Links open the category on GitHub. Check project maintenance and compatibility before installing anything.")
        OutlinedTextField(query, { query = it }, label = { Text("Search tools or tasks") }, singleLine = true)
        if (unavailable) Text("No browser available to open GitHub.")
        val matches = findGuides(query)
        if (matches.isEmpty()) Text("No matches. Try backup or module.")
        matches.forEach { guide ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(guide.name, style = MaterialTheme.typography.titleMedium)
                    Text(guide.purpose)
                    TextButton(onClick = {
                        val uri = android.net.Uri.parse("https://github.com/awesome-android-root/awesome-android-root/blob/main/docs/apps-and-modules/${guide.page}.md")
                        try {
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                            unavailable = false
                        } catch (e: android.content.ActivityNotFoundException) {
                            unavailable = true
                        } catch (e: SecurityException) {
                            unavailable = true
                        }
                    }) { Text("Open category on GitHub") }
                }
            }
        }
        HorizontalDivider()
        CatalogPanel()
    }
}
