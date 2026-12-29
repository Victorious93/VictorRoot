// Victorious <Victorious93@users.noreply.github.com>
package com.victorious.victorroot

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

@Composable
internal fun RuleTransfer(current: DiagnosticRules, self: String, applyRules: (DiagnosticRules) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var incoming by remember { mutableStateOf<DiagnosticRules?>(null) }
    fun transfer(work: suspend () -> String) {
        incoming = null
        busy = true
        status = ""
        scope.launch {
            try {
                status = work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "Transfer failed. Check file format, package names and document access."
            } finally { busy = false }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) transfer {
            val snapshot = current
            try {
                require(uri.scheme == "content")
                withContext(Dispatchers.IO) {
                    snapshot.exportVerified(
                        { requireNotNull(resolver.openOutputStream(uri, "wt")) },
                        { requireNotNull(resolver.openInputStream(uri)) }
                    )
                }
                "Saved and verified the exported rules."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "Could not verify the backup. Keep your previous copy and export again to another location."
            }
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) transfer {
            val known = managers.map { it.id }.toSet() + self
            incoming = withContext(Dispatchers.IO) {
                requireNotNull(resolver.openInputStream(uri)).use { DiagnosticRules.read(it, known) }
            }
            ""
        }
    }
    Text("Back up diagnostic rules", style = MaterialTheme.typography.titleLarge)
    Text("The text file includes blocks, one-time limits and required package names. It excludes approvals, certificates and history. Save it outside app storage before uninstalling.")
    OutlinedButton(enabled = !busy, onClick = { save.launch("VictorSU-rules.txt") }) { Text("Export rules") }
    OutlinedButton(enabled = !busy, onClick = { load.launch(arrayOf("*/*")) }) { Text("Review backup") }
    if (busy) Text("Transferring rules…")
    if (status.isNotEmpty()) Text(status)
    incoming?.let { backup ->
        val merged = runCatching { current.merge(backup) }.getOrNull()
        if (merged == null) {
            Text("Conflicting app requirements. Nothing can be applied.")
        } else {
            Text("After import", style = MaterialTheme.typography.titleMedium)
            for (action in LocalAction.entries) {
                Text(action.label + " · " + (if (action in merged.blocks) "Blocked" else "Ask") +
                    (if (action in merged.single) " · One-time only" else "") +
                    "\nRequired app · " + (merged.packages[action] ?: "None"))
            }
            Text("Import clears timers and keeps existing restrictions. Required apps need a matching local reference. Verify and save missing references in App identity.")
            Button(enabled = !busy && merged != current, onClick = {
                applyRules(merged)
                incoming = null
                status = "Restrictions applied. Local approvals cleared."
            }) { Text("Apply restrictions") }
            if (merged == current) Text("Current rules already cover this backup.")
        }
        TextButton(enabled = !busy, onClick = { incoming = null }) { Text("Dismiss review") }
    }
}
