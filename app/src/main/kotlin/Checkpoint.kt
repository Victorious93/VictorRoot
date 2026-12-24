package com.victorious.victorroot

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
        state == "Present" && base.values[id] != "Present"
    }.keys.sorted()

@Composable
internal fun CheckpointPanel(current: Snapshot?) {
    val file = File(LocalContext.current.filesDir, "module-checkpoints.bin")
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var base by remember { mutableStateOf<Snapshot?>(null) }
    var clear by remember { mutableStateOf(false) }

    suspend fun refresh(action: () -> List<Snapshot>) {
        try {
            base = withContext(Dispatchers.IO) { action().firstOrNull() }
            failed = false
        } catch (e: java.io.IOException) {
            failed = true
        } catch (e: IllegalArgumentException) {
            failed = true
        } finally {
            busy = false
        }
    }
    LaunchedEffect(Unit) { refresh { History.read(file) } }
    Text("Recovery checkpoint", style = MaterialTheme.typography.titleMedium)
    Text("Save a complete scan after a stable boot. Up to five scans stay on this device separately from history. Only the latest is used. This cannot restore files or rescue a bootloop.")
    val saved = base
    when {
        busy -> Text("Updating checkpoint…")
        failed -> Text("Checkpoint unavailable. Clear checkpoints to start again.")
        saved == null -> Text("No checkpoint saved.")
        else -> {
            Text("Stable scan · ${Date(saved.time)}")
            if (current != null && current.time > saved.time) {
                val candidates = reviewCandidates(saved, current)
                Text("New or unmarked folders to review: " + candidates.joinToString().ifEmpty { "None" })
                Text("These markers cannot confirm a cause, version change or successful load.")
                compareScans(saved, current, true).forEach { Text(it) }
            } else Text("Run a newer complete scan for comparison.")
        }
    }
    if (current != null && !failed && (saved == null || current.time > saved.time)) {
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            scope.launch { refresh { History.save(file, current) } }
        }) { Text("Mark this scan as stable") }
    }
    if (saved != null || failed) {
        TextButton(enabled = !busy, onClick = { clear = true }) { Text("Clear checkpoints") }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false },
        title = { Text("Delete all recovery checkpoints?") },
        text = { Text("Scan history and installed modules will stay unchanged.") },
        confirmButton = { TextButton(onClick = {
            clear = false
            busy = true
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
    }
}
