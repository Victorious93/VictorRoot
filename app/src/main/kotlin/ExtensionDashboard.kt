package com.victorious.victorroot

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.victorious.extensions.Content
import com.victorious.extensions.Manifest
import com.victorious.extensions.publisherControls
import com.victorious.extensions.PackageSource
import com.victorious.extensions.VictorExtensions
import java.io.IOException
import kotlinx.coroutines.*

internal val demoFiles = listOf("health.vext", "night.vtheme", "review.vflow")

internal fun reviewExtensions(sources: List<PackageSource>) =
    VictorExtensions.review("VictorRoot", sources)

internal fun summaryText(key: String, tools: String?, modules: Int?): String = when (key) {
    "toolbox.summary" -> tools ?: "Open Toolbox to check visible utilities."
    "modules.summary" -> modules?.let { "Last complete scan · $it module folders" }
        ?: "No complete scan available. Module scans are controlled in System Center."
    else -> "Unsupported request"
}

private fun selected(context: Context, uris: List<Uri>): List<PackageSource> {
    require(uris.size in 1..128) { "Choose up to 128 packages." }
    val resolver = context.contentResolver
    return uris.map { uri ->
        require(uri.scheme == "content")
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: throw IOException()
        PackageSource(name.lowercase()) { resolver.openInputStream(uri) ?: throw IOException() }
    }
}

@Composable
internal fun ExtensionDashboard(
    packages: List<Manifest>, replace: (List<Manifest>) -> Unit,
    tools: String?, modules: Int?, managers: Int?, navigate: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    var builtIns by remember { mutableStateOf<List<Manifest>?>(null) }
    fun load(demo: Boolean = false, sources: () -> List<PackageSource>) {
        if (busy) return
        busy = true
        message = ""
        expanded = null
        builtIns = null
        replace(emptyList())
        scope.launch {
            try {
                val result = runInterruptible(Dispatchers.IO) { reviewExtensions(sources()) }
                if (demo) builtIns = result
                replace(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                val detail = e.message.orEmpty()
                message = when {
                    detail.startsWith("Missing dependency ") -> "$detail. Select it together with the original file."
                    detail.startsWith("Version mismatch for ") || detail.startsWith("Dependency cycle at ") -> detail
                    detail == "Schema or host mismatch" -> "Choose only VictorRoot packages using schema 1."
                    detail == "Duplicate package ID" -> "Select one version of each package."
                    else -> "Invalid package. Check the type, requested access and size limits."
                }
            } catch (_: IOException) {
                message = "Could not read the selection. Check the files and JSON format."
            } catch (_: RuntimeException) {
                message = "Review unavailable. Check document access and format."
            } finally {
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) load { selected(context, uris) }
    }
    val publisher = publisherControls(packages) { summaryText(it, tools, modules) }
    val demo = builtIns === packages
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Extensions", style = MaterialTheme.typography.headlineMedium)
            Text("Review VictorRoot cards, themes and diagnostic flows. Select dependencies together. Up to 128 files, 64 KiB each.")
            Text("Preview only · No access granted")
            Button(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) { Text("Review packages") }
            OutlinedButton(enabled = !busy, onClick = {
                load(demo = true) { demoFiles.map { name -> PackageSource(name) { context.assets.open("extensions/$name") } } }
            }) { Text("Try the three examples") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
        }
        item {
            Text("Device context", style = MaterialTheme.typography.titleMedium)
            Text(managers?.let { "$it visible manager entries" } ?: "Manager scan pending")
            TextButton(onClick = { navigate("Providers") }) { Text("Review providers") }
            TextButton(onClick = { navigate("Toolbox") }) { Text("Open Toolbox and Doctor") }
        }
        if (packages.isNotEmpty()) item {
            Text("${packages.size} reviewed • Dependency order", style = MaterialTheme.typography.titleMedium)
            Text(if (demo) "Built-in examples show earlier scans locally." else "Verify signed files above the cards to view individual scan summaries. No extension code runs.")
            TextButton(onClick = { expanded = null; replace(emptyList()) }) { Text("Clear review") }
        }
        if (packages.isNotEmpty()) item { publisher() }
        items(packages, key = { it.id }) { pkg ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pkg.name, style = MaterialTheme.typography.titleLarge)
                    Text("${pkg.id} · ${pkg.version}")
                    when (val c = pkg.content) {
                        is Content.Card -> {
                            Text(c.title, style = MaterialTheme.typography.titleMedium)
                            Text(if (demo) summaryText(c.source, tools, modules) else c.source)
                        }
                        is Content.Theme -> {
                            fun color(hex: String) = Color(android.graphics.Color.parseColor(hex))
                            Column(Modifier.fillMaxWidth().background(color(c.background)).padding(12.dp)) {
                                Text("VictorRoot", color = color(c.foreground))
                                Text("Accent sample", color = color(c.accent))
                            }
                            Text("Theme sample · ${c.background} / ${c.foreground} / ${c.accent}")
                        }
                        is Content.Flow -> {
                            Text("Diagnostic preview", style = MaterialTheme.typography.titleMedium)
                            c.steps.forEachIndexed { index, key ->
                                Text("${index + 1}. $key")
                                if (demo) Text(summaryText(key, tools, modules))
                            }
                        }
                    }
                    Text("Requests · " + pkg.requests.joinToString().ifEmpty { "None" })
                    TextButton(onClick = { expanded = if (expanded == pkg.id) null else pkg.id }) {
                        Text(if (expanded == pkg.id) "Hide details" else "Dependencies and SHA-256")
                    }
                    if (expanded == pkg.id) {
                        Text("Requires · " + pkg.requires.entries.joinToString { "${it.key} @ ${it.value}" }.ifEmpty { "None" })
                        SelectionContainer { Text(pkg.sha256) }
                        Text("Compare with a trusted reference before relying on this file.")
                    }
                }
            }
        }
    }
}
