package com.victorious.victorroot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun Providers(inventory: Map<Manager, Status>?, log: ActivityLog, select: (RootMethod) -> Unit) {
    val context = LocalContext.current
    val preview = remember { bundledEngine(context) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Providers", style = MaterialTheme.typography.headlineMedium)
        Text("Visible packages do not prove which provider grants root. Selecting a method opens its installer without requesting access.")
        for (method in RootMethod.entries) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(method.label, style = MaterialTheme.typography.titleLarge)
                    Text(when (method) {
                        RootMethod.MAGISK -> if (preview) "ARM64 test image creation available. No flashing."
                            else "Inspect and compare images. Test image creation requires the ARM64 preview."
                        RootMethod.KERNELSU -> "Compare the running kernel, imported kernel and optional module. No module loading."
                        RootMethod.APATCH -> "Check a kernel configuration and inspect boot images. No patch engine. FolkPatch is a separate KernelPatch-based manager. Its listing here does not establish APatch compatibility."
                    })
                    val entries = inventory?.filterKeys { it.id in providerManagers(method) }
                    if (entries == null) Text("Scanning…")
                    entries?.forEach { (manager, state) ->
                        Text(manager.name + " · " + when (state) {
                            is Status.Visible -> "Visible" + (state.version?.let { " · " + it.take(30) } ?: "")
                            Status.Restricted -> "Check blocked"
                            Status.Unseen -> "Not visible"
                        }, style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedButton(onClick = { select(method) }) { Text("Inspect with ${method.label}") }
                }
            }
        }
        ClientPanel(log)
    }
}
