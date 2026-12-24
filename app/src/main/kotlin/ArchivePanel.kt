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
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && work == null) {
            archive = null
            message = ""
            work = scope.launch {
                try {
                    archive = runInterruptible(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { inspectArchive(context.cacheDir, it) }
                            ?: throw IOException()
                    }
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
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Inspect module ZIP") }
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
        TextButton(onClick = { archive = null }) { Text("Clear review") }
    }
}
