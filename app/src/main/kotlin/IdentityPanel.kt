@file:Suppress("DEPRECATION")

package com.victorious.victorroot

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.*

private val signingFlags: Int
    get() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES

private fun PackageInfo.identity(): SigningIdentity {
    val certs = if (Build.VERSION.SDK_INT >= 28) {
        val info = requireNotNull(signingInfo)
        if (info.hasMultipleSigners()) requireNotNull(info.apkContentsSigners).toList()
        else listOf(requireNotNull(info.signingCertificateHistory?.lastOrNull()))
    } else requireNotNull(signatures).toList()
    val version = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()
    return SigningIdentity(packageName, version, certs.map { fingerprint(it.toByteArray()) }.toSet())
}

internal fun lookup(context: Context, pkg: String): InstalledIdentity? = try {
    val info = context.packageManager.getPackageInfo(pkg, signingFlags)
    require(info.packageName == pkg)
    InstalledIdentity(info.identity(), requireNotNull(info.applicationInfo).uid, info.sharedUserId != null)
} catch (_: PackageManager.NameNotFoundException) {
    null
} catch (_: RuntimeException) {
    null
}

@Composable
internal fun IdentityPanel(required: Map<LocalAction, String>, change: (Map<LocalAction, String>) -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences("identity_references", Context.MODE_PRIVATE) }
    val apps = remember { listOf(Manager("VictorRoot", context.packageName)) + managers }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(apps.first()) }
    var saved by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<InstalledIdentity?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    fun refresh(app: Manager) {
        if (busy) return
        selected = app
        current = null
        message = ""
        saved = prefs.getString(app.id, null)
        busy = true
        scope.launch {
            try { current = withContext(Dispatchers.IO) { lookup(context, app.id) } }
            finally { busy = false }
        }
    }
    Text("App identity", style = MaterialTheme.typography.titleLarge)
    Text("Compare package names, UIDs and current signing certificates. A saved reference records what you saw. It never grants access.")
    Text("Each action can require a different app. A missing or changed identity stops that action. Editing a requirement clears both timed approvals. This cannot identify the actual su provider.")
    for ((action, pkg) in required) {
        Text("${action.label} · $pkg")
        OutlinedButton(enabled = !busy, onClick = { change(required - action) }) {
            Text("Clear requirement · ${action.label}")
        }
    }
    Box {
        OutlinedButton(enabled = !busy, onClick = { expanded = true }) { Text("Select app · ${selected.name}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            apps.forEach { app ->
                DropdownMenuItem(text = { Text(app.name) }, onClick = {
                    expanded = false
                    refresh(app)
                })
            }
        }
    }
    LaunchedEffect(Unit) { refresh(apps.first()) }
    Text(selected.id)
    Text(if (busy) "Reading…" else compareIdentity(current, saved).label)
    current?.let { item ->
        Text("UID ${item.uid} · version code ${item.apk.version}")
        Text("Current signer SHA-256")
        SelectionContainer { Text(item.apk.signers.sorted().joinToString("\n")) }
        if (!item.shared && saved != item.record()) {
            OutlinedButton(enabled = !busy, onClick = { confirm = true }) {
                Text(if (saved == null) "Save reference" else "Replace reference")
            }
        }
    }
    if (matchesReference(selected.id, saved, current)) {
        for (action in LocalAction.entries) {
            if (action !in required) {
                OutlinedButton(enabled = !busy, onClick = { change(required + (action to selected.id)) }) {
                    Text("Require ${selected.name} · ${action.label}")
                }
            }
        }
    }
    if (saved != null) {
        if (saved != current?.record()) {
            Text("Saved UID and signers")
            SelectionContainer { Text(saved.orEmpty().split('|').let { fields ->
                if (fields.size == 4) fields[1] + "\n" + fields[3].replace(",", "\n") else "Unreadable"
            }) }
        }
        if (selected.id in required.values) Text("Forgetting this reference keeps linked diagnostics locked until you save a reference or stop requiring it.")
        TextButton(enabled = !busy, onClick = {
            prefs.edit().remove(selected.id).apply()
            if (selected.id in required.values) change(required)
            saved = null
            message = ""
        }) { Text("Forget reference") }
    }
    TextButton(enabled = !busy, onClick = { refresh(selected) }) { Text("Refresh identity") }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Save this identity locally?") },
        text = { Text("Check ${selected.name} against a trusted source first. This replaces any previous reference. If required for diagnostics, the new identity will be used immediately.") },
        confirmButton = { TextButton(onClick = {
            confirm = false
            val observed = current
            val pkg = selected.id
            busy = true
            scope.launch {
                try {
                    val latest = withContext(Dispatchers.IO) { lookup(context, pkg) }
                    if (observed != null && !observed.shared && latest == observed) {
                        saved = observed.record()
                        prefs.edit().putString(pkg, saved).apply()
                        if (pkg in required.values) change(required)
                        message = "Reference saved."
                    } else {
                        current = latest
                        message = "App changed or unavailable. Nothing saved."
                    }
                } finally { busy = false }
            }
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
    if (message.isNotEmpty()) Text(message)
    HorizontalDivider()
    UpdatePanel(context)
}

@Composable
private fun UpdatePanel(context: Context) {
    val scope = rememberCoroutineScope()
    var expected by remember { mutableStateOf("") }
    var actual by remember { mutableStateOf("") }
    var report by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    val result = runInterruptible(Dispatchers.IO) {
                        val installed = requireNotNull(lookup(context, context.packageName)).apk
                        val (archive, digest) = context.contentResolver.openInputStream(uri)?.use { stream ->
                            inspectApkBytes(context.cacheDir, stream) { temp ->
                                requireNotNull(context.packageManager.getPackageArchiveInfo(temp.path, signingFlags)).identity()
                            }
                        } ?: throw IOException()
                        (compareUpdate(installed, archive).label +
                            "\nVersion codes · ${installed.version} → ${archive.version}" +
                            "\nFile signer SHA-256\n" + archive.signers.sorted().joinToString("\n")) to digest
                    }
                    report = result.first
                    actual = result.second
                } catch (e: CancellationException) {
                    throw e
                } catch (_: IOException) {
                    report = "Could not read or clean up the temporary APK. Check access and storage."
                } catch (_: RuntimeException) {
                    report = "Cannot compare. Choose one signed APK up to 128 MiB."
                } finally { busy = false }
            }
        }
    }
    Text("VictorRoot update check", style = MaterialTheme.typography.titleLarge)
    Text("Compare a downloaded APK with this installed VictorRoot. No installation or root request. Back up private files before uninstalling.")
    OutlinedButton(enabled = !busy, onClick = {
        report = ""
        actual = ""
        picker.launch(arrayOf("*/*"))
    }) { Text(if (busy) "Comparing…" else "Check downloaded APK") }
    if (actual.isNotEmpty()) {
        SelectionContainer { Text("APK file SHA-256\n$actual") }
        OutlinedTextField(
            value = expected,
            onValueChange = { expected = if (it.length <= 256) it else "" },
            label = { Text("Expected file SHA-256 (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(apkDigestStatus(expected, actual))
    }
    if (report.isNotEmpty()) SelectionContainer { Text(report) }
}
