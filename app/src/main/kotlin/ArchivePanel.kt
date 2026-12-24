package com.victorious.victorroot

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.IOException
import java.util.zip.ZipException

@Composable
internal fun ArchivePanel(scan: Snapshot?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var work by remember { mutableStateOf<Job?>(null) }
    var archive by remember { mutableStateOf<ModuleArchive?>(null) }
    var update by remember { mutableStateOf<ModuleArchive?>(null) }
    var pickingUpdate by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val forUpdate = pickingUpdate
        pickingUpdate = false
        if (uri != null && work == null && (!forUpdate || archive != null)) {
            update = null
            if (!forUpdate) archive = null
            message = ""
            work = scope.launch {
                try {
                    val result = runInterruptible(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { inspectArchive(context.cacheDir, it) }
                            ?: throw IOException()
                    }
                    if (forUpdate) update = result else archive = result
                } catch (e: CancellationException) {
                    message = "Review canceled."
                    throw e
                } catch (_: IllegalArgumentException) {
                    message = "Unsupported ZIP, unsafe or duplicate names, or invalid root module.prop."
                } catch (_: ZipException) {
                    message = "Unreadable ZIP. Check the download."
                } catch (_: IOException) {
                    message = "Could not read the module. Check the file and available cache space."
                } catch (_: SecurityException) {
                    message = "File access denied."
                } catch (_: UnsupportedOperationException) {
                    message = "This provider cannot open the file."
                } finally {
                    work = null
                }
            }
        }
    }
    Text("Review a module ZIP", style = MaterialTheme.typography.titleMedium)
    Text("Up to 64 MiB and 4,096 entries. Uses temporary cache space. No root, installation or script execution.")
    if (work == null) {
        OutlinedButton(onClick = { pickingUpdate = false; picker.launch(arrayOf("*/*")) }) { Text("Inspect module ZIP") }
    } else {
        TextButton(onClick = { work?.cancel() }) { Text("Cancel review") }
    }
    if (message.isNotEmpty()) Text(message)
    archive?.let { info ->
        Text("From module.prop", style = MaterialTheme.typography.titleSmall)
        Text("${info.name} · ${info.version}\nAuthor · ${info.author}\nID · ${info.id}")
        Text(info.comparison(scan))
        Text("Recognized paths · ${info.entries} total ZIP entries")
        Text(info.features.joinToString("\n").ifEmpty { "No recognized feature paths." })
        info.webPreview?.let { preview ->
            var visible by remember(info) { mutableStateOf(false) }
            TextButton(onClick = { visible = !visible }) {
                Text(if (visible) "Hide WebUI outline" else "Preview WebUI")
            }
            if (visible) {
                Text("Static outline · Untrusted page text. Scripts, links and controls are inactive.")
                Card {
                    androidx.compose.foundation.layout.Column {
                        Text(preview.title, style = MaterialTheme.typography.titleMedium)
                        preview.lines.forEach { Text(it) }
                    }
                }
                Text("End of page outline")
            }
        }
        var show by remember(info) { mutableStateOf(false) }
        var search by remember(info) { mutableStateOf("") }
        var page by remember(info, search) { mutableIntStateOf(0) }
        TextButton(onClick = { show = !show }) { Text(if (show) "Hide files" else "Browse ZIP files") }
        if (show) {
            OutlinedTextField(search, { search = it.take(100) }, singleLine = true, label = { Text("Filter by file or extension") })
            val matches = remember(info, search) { info.paths.filter { it.contains(search, ignoreCase = true) } }
            Text("${matches.size} matching entries")
            if (page > 0) TextButton(onClick = { page-- }) { Text("Previous 20") }
            matches.drop(page * 20).take(20).forEach { Text(it) }
            if ((page + 1) * 20 < matches.size) TextButton(onClick = { page++ }) { Text("Next 20") }
        }
        SelectionContainer { Text("ZIP SHA-256\n${info.sha256}") }
        Text("Names and author are self-reported. Compare the checksum with a trusted source. This review cannot establish safety or compatibility.")
        UpdateComparison(info, update, busy = work != null,
            onPick = { pickingUpdate = true; picker.launch(arrayOf("*/*")) },
            onClear = { update = null })
        TextButton(onClick = { archive = null; update = null }) { Text("Clear review") }
    }
}

@Composable
private fun UpdateComparison(old: ModuleArchive, new: ModuleArchive?, busy: Boolean, onPick: () -> Unit, onClear: () -> Unit) {
    Text("Compare with another release", style = MaterialTheme.typography.titleSmall)
    if (new == null) {
        Text("Pick a second ZIP, such as an update, to list added, removed and changed files against this review.")
        if (!busy) OutlinedButton(onClick = onPick) { Text("Compare with another ZIP") }
        return
    }
    Text("${new.name} · ${new.version}\nID · ${new.id}")
    ComparisonResult(old, new)
    SelectionContainer { Text("Second ZIP SHA-256\n${new.sha256}") }
    Text("Both files were read on this phone. A file list cannot show what changed code does or whether an update is safe. Nothing was installed or run.")
    TextButton(onClick = onClear) { Text("Clear comparison") }
}

// Shared by the ZIP review and the catalog. old is the earlier release, new the candidate.
@Composable
internal fun ComparisonResult(old: ModuleArchive, new: ModuleArchive) {
    val diff = remember(old, new) { compareModules(old, new) }
    when {
        !diff.sameId -> Text("Different module ID. This ZIP is not a release of the reviewed module, so files were not compared.")
        diff.identical -> Text("Both ZIP files have the same SHA-256. Their contents are identical.")
        diff.added == null -> Text("File comparison unavailable. One ZIP holds more than 256 MiB of uncompressed content.")
    }
    Text(diff.version)
    if (diff.sameId && !diff.identical && diff.added != null) {
        Text("${diff.added.size} added · ${diff.removed.orEmpty().size} removed · ${diff.changed.orEmpty().size} changed files")
        val sensitive = diff.sensitive
        if (sensitive.isNotEmpty()) {
            Text("Added or changed scripts, code and boot-time files", style = MaterialTheme.typography.titleSmall)
            sensitive.take(20).forEach { Text(it) }
            if (sensitive.size > 20) Text("${sensitive.size - 20} more in the full lists below.")
        }
        var show by remember(diff) { mutableStateOf(false) }
        TextButton(onClick = { show = !show }) { Text(if (show) "Hide file changes" else "Browse file changes") }
        if (show) {
            val rows = remember(diff) {
                diff.added.map { "Added · $it" } + diff.removed.orEmpty().map { "Removed · $it" } +
                    diff.changed.orEmpty().map { "Changed · $it" }
            }
            var page by remember(diff) { mutableIntStateOf(0) }
            if (rows.isEmpty()) Text("No file differences. Only the ZIP packaging differs.")
            if (page > 0) TextButton(onClick = { page-- }) { Text("Previous 20") }
            rows.drop(page * 20).take(20).forEach { Text(it) }
            if ((page + 1) * 20 < rows.size) TextButton(onClick = { page++ }) { Text("Next 20") }
        }
    }
    if (diff.sameId && diff.newFeatures.isNotEmpty()) Text("New recognized features · " + diff.newFeatures.joinToString(", "))
    if (diff.sameId && diff.droppedFeatures.isNotEmpty()) Text("No longer present · " + diff.droppedFeatures.joinToString(", "))
}
