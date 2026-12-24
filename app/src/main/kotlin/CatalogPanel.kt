package com.victorious.victorroot

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.util.Date

private sealed interface ArtifactResult {
    data class Reviewed(val module: CatalogModule, val archive: ModuleArchive) : ArtifactResult
    data class Failed(val module: CatalogModule, val reason: String) : ArtifactResult
}

@Composable
internal fun CatalogPanel() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("module_catalog", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(prefs.getString("url", "") ?: "") }
    var key by remember { mutableStateOf(prefs.getString("key", "") ?: "") }
    var catalog by remember { mutableStateOf<Catalog?>(null) }
    var artifact by remember { mutableStateOf<ArtifactResult?>(null) }
    var local by remember { mutableStateOf<ModuleArchive?>(null) }
    var message by remember { mutableStateOf("") }
    var work by remember { mutableStateOf<Job?>(null) }
    val keyPrint = remember(key) {
        try { sha256Hex(decodePublisherKey(key).encoded) } catch (_: Exception) { null }
    }
    val urlValid = remember(url) { try { checkUrl(url); true } catch (_: Exception) { false } }

    fun launchWork(block: suspend () -> Unit) {
        if (work != null) return
        message = ""
        work = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                message = "Canceled."
                throw e
            } catch (e: IllegalArgumentException) {
                message = e.message ?: "The listing or download was rejected."
            } catch (e: IOException) {
                message = "Network or file error. Check the address and your connection. Nothing was accepted."
            } catch (e: SecurityException) {
                message = "Network access denied."
            } finally {
                work = null
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || artifact !is ArtifactResult.Reviewed) return@rememberLauncherForActivityResult
        local = null
        launchWork {
            local = withContext(Dispatchers.IO) {
                try {
                    (context.contentResolver.openInputStream(uri) ?: throw IOException()).use { inspectArchive(context.cacheDir, it) }
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("Unsupported ZIP, unsafe or duplicate names, or invalid root module.prop.", e)
                }
            }
        }
    }
    Text("Module catalog", style = MaterialTheme.typography.titleLarge)
    Text("Optional and online. VictorRoot downloads a listing only when you tap, and accepts it only if its signature matches the publisher key you enter, it has not expired and it is not older than one you accepted before. Downloads are checked against the signed SHA-256, reviewed like a local ZIP, then deleted. Nothing is installed.")
    OutlinedTextField(url, { url = it.take(512).trim(); catalog = null; artifact = null; local = null }, singleLine = true,
        label = { Text("Listing address (https)") })
    OutlinedTextField(key, { key = it.take(200).trim(); catalog = null; artifact = null; local = null }, singleLine = true,
        label = { Text("Publisher P-256 public key (base64)") })
    Text(keyPrint?.let { "Key fingerprint · $it\nCompare it with one the publisher gave you another way." }
        ?: if (key.isEmpty()) "No publisher key entered." else "Not a P-256 public key.")
    if (work == null) {
        OutlinedButton(enabled = urlValid && keyPrint != null, onClick = {
            prefs.edit().putString("url", url).putString("key", key).apply()
            artifact = null; local = null
            launchWork {
                val nowSeconds = System.currentTimeMillis() / 1000
                val last = prefs.getLong("issued:$keyPrint", -1L).takeIf { it >= 0 }
                val accepted = withContext(Dispatchers.IO) {
                    val index = downloadBytes(url, INDEX_LIMIT)
                    val signature = downloadBytes("$url.sig", SIGNATURE_LIMIT)
                    parseCatalog(index, signature, key, nowSeconds, last)
                }
                prefs.edit().putLong("issued:${accepted.keySha256}", accepted.issued).apply()
                catalog = accepted
            }
        }) { Text("Download listing") }
    } else {
        TextButton(onClick = { work?.cancel() }) { Text("Cancel") }
    }
    if (message.isNotEmpty()) Text(message)
    catalog?.let { list ->
        Text("${list.publisher} · ${list.modules.size} modules", style = MaterialTheme.typography.titleMedium)
        Text("Origin · ${checkUrl(url).host}\nIssued ${Date(list.issued * 1000)} · expires ${Date(list.expires * 1000)}")
        Text("Names, versions and changelogs are written by the publisher. A valid signature shows the listing came from the holder of this key, not that the modules are safe.")
        list.modules.forEach { module ->
            var open by remember(list, module.id) { mutableStateOf(false) }
            Card {
                androidx.compose.foundation.layout.Column {
                    Text("${module.name} · ${module.version}", fontWeight = FontWeight.Medium)
                    Text("ID ${module.id} · versionCode ${module.versionCode} · ${"%.1f".format(module.size / 1048576.0)} MiB")
                    if (module.changelog.isNotEmpty()) {
                        TextButton(onClick = { open = !open }) { Text(if (open) "Hide changelog" else "Changelog") }
                        if (open) Text(module.changelog)
                    }
                    if (work == null) TextButton(onClick = {
                        artifact = null; local = null
                        launchWork {
                            artifact = withContext(Dispatchers.IO) {
                                val file = File.createTempFile("catalog-", ".zip", context.cacheDir)
                                try {
                                    fetchArtifact(module, file)
                                    val archive = file.inputStream().use { inspectArchive(context.cacheDir, it) }
                                    ArtifactResult.Reviewed(module, archive)
                                } catch (e: IllegalArgumentException) {
                                    ArtifactResult.Failed(module, e.message ?: "Rejected")
                                } finally {
                                    file.delete()
                                }
                            }
                        }
                    }) { Text("Download and review") }
                }
            }
        }
        TextButton(onClick = { catalog = null; artifact = null; local = null }) { Text("Clear listing") }
    }
    when (val result = artifact) {
        null -> {}
        is ArtifactResult.Failed -> Text("${result.module.name} · ${result.reason}. The file was deleted.")
        is ArtifactResult.Reviewed -> {
            val info = result.archive
            Text("Reviewed ${result.module.name}", style = MaterialTheme.typography.titleMedium)
            Text("Size and SHA-256 match the signed listing.")
            Text(if (info.id == result.module.id) "module.prop ID matches the listing · ${info.id}"
                else "module.prop ID ${info.id} does not match the listing ID ${result.module.id}. Treat this as a warning sign.")
            Text("${info.name} · ${info.version} · author ${info.author}")
            Text(info.features.joinToString("\n").ifEmpty { "No recognized feature paths." })
            SelectionContainer { Text("ZIP SHA-256\n${info.sha256}") }
            Text("The downloaded file was deleted after review. Nothing was installed or run.")
            Text("Compare with the release you have", style = MaterialTheme.typography.titleSmall)
            val mine = local
            if (mine == null) {
                Text("Pick the ZIP of the version you use now to see what this download adds, removes or changes.")
                if (work == null) OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Compare with a ZIP on this phone") }
            } else {
                Text("Your ZIP · ${mine.name} · ${mine.version}")
                ComparisonResult(old = mine, new = info)
                TextButton(onClick = { local = null }) { Text("Clear comparison") }
            }
        }
    }
    TextButton(enabled = work == null, onClick = {
        prefs.edit().clear().apply()
        url = ""; key = ""; catalog = null; artifact = null; local = null; message = "Source and accepted listing dates forgotten."
    }) { Text("Forget catalog source") }
}
