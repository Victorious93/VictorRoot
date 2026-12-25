package com.victorious.victorroot

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ModulePlanPanel(scan: Snapshot?, managers: Map<Manager, Status>?, log: ActivityLog) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<ModulePlan?>(null) }
    var pending by remember { mutableStateOf<ModulePlan?>(null) }
    var approval by remember { mutableStateOf<ModulePlan?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var damaged by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var result by remember(plan, scan) { mutableStateOf<Verification?>(null) }
    var showChoices by remember { mutableStateOf(false) }

    suspend fun sync(change: Boolean = false, next: ModulePlan? = null, reset: Boolean = false) {
        busy = true
        result = null
        val previous = plan
        var erased = false
        try {
            plan = withContext(Dispatchers.IO) {
                val file = File(context.noBackupFilesDir, "module-recovery-v1")
                if (reset) erased = PlanStore.resetDamaged(file)
                else if (change) PlanStore.replace(file, previous, next)
                PlanStore.read(file)
            }
            failed = false
            damaged = false
            note = if (reset && !erased) "The plan changed. Nothing was erased." else ""
            if (erased) log.record(Event.PLAN_CLEARED)
            if (change) log.record(if (next == null) Event.PLAN_CLEARED else Event.PLAN_SAVED)
        } catch (e: Exception) {
            if (e !is IOException && e !is IllegalArgumentException && e !is SecurityException) throw e
            damaged = !change && !reset && (e is IllegalArgumentException || e is java.io.EOFException || e is java.io.UTFDataFormatException)
            failed = true
        } finally {
            busy = false
        }
    }

    LaunchedEffect(Unit) { sync() }
    CheckpointPanel(scan, !busy && !failed && plan == null) { pending = it }
    Text("Module recovery", style = MaterialTheme.typography.titleMedium)
    val active = plan
    when {
        busy -> Text("Checking recovery data…")
        failed -> {
            Text("Recovery data unavailable or changed. Nothing will be overwritten.")
            if (damaged) TextButton(onClick = { clearing = true }) { Text("Reset damaged plan") }
            TextButton(onClick = { scope.launch { sync() } }) { Text("Reload plan") }
        }
        active == null -> {
            Text("Plan one module change. Start with a complete scan under two minutes old, with no pending removals.")
            if (scan != null && eligibleBaseline(scan, System.currentTimeMillis())) {
                TextButton(onClick = { showChoices = !showChoices }) {
                    Text(if (showChoices) "Hide choices" else "Choose one module")
                }
                if (showChoices) scan.values.forEach { (id, state) ->
                    TextButton(onClick = { pending = ModulePlan(scan, id) }) {
                        Text((if (state == PRESENT) "Plan disable" else "Plan enable") + " · " + id)
                    }
                }
            }
        }
        else -> {
            Text(if (active.restoring) "Restore original marker" else "Planned change", style = MaterialTheme.typography.titleSmall)
            Text("${active.action} ${active.id} · Check the module identity in your trusted manager first.")
            Text("Baseline · ${DateFormat.getDateTimeInstance().format(Date(active.before.time))} · ${active.original}")
            Text("Expected · ${active.target}. Saving a plan changes no files in the module. A reboot may affect startup. Keep an independent recovery method available.")
            Button(onClick = { approval = active }) { Text("${active.action} with root…") }
            Text("Alternatively, make the change in your trusted manager.")
            managers?.forEach { (manager, status) ->
                if (status is Status.Visible && manager.id != "moe.shizuku.privileged.api") {
                    TextButton(onClick = {
                        result = null
                        note = try {
                            val intent = context.packageManager.getLaunchIntentForPackage(manager.id)
                                ?: throw ActivityNotFoundException()
                            context.startActivity(intent.setPackage(manager.id))
                            "Return here and verify after the manual change."
                        } catch (_: ActivityNotFoundException) {
                            "Open your manager manually."
                        } catch (_: SecurityException) {
                            "Android blocked the launch. Open your manager manually."
                        }
                    }) { Text("Open ${manager.name}") }
                }
            }
            Text("Verification requests root for a fresh read-only module scan.")
            Button(onClick = {
                if (!busy) {
                    busy = true
                    result = null
                    note = ""
                    log.record(Event.MODULE_REQUEST)
                    scope.launch {
                        try {
                            val list = runInterruptible(Dispatchers.IO) { scanModules() }
                            val check = active.verify(list?.let { moduleSnapshot(System.currentTimeMillis(), it) })
                            result = check
                            log.record(if (check.result == MarkerResult.MATCH) Event.MARKER_MATCH else Event.MARKER_UNCONFIRMED)
                        } finally {
                            busy = false
                        }
                    }
                }
            }) { Text("Verify markers with root") }
            result?.let {
                Text(when (it.result) {
                    MarkerResult.MATCH -> if (active.restoring) "Original markers matched at verification." else "Requested marker matched at verification."
                    MarkerResult.UNCHANGED -> "Expected marker not observed. Review the manager before retrying."
                    MarkerResult.DRIFT -> "Other folders or markers changed. Review the full inventory before proceeding."
                    MarkerResult.UNKNOWN -> "Cannot verify. Check access, scan completeness and pending removals."
                })
                if (it.differences.isNotEmpty()) {
                    Text("Expected → observed", style = MaterialTheme.typography.titleSmall)
                    it.differences.forEach { difference -> Text(difference) }
                }
                Text("Markers cannot confirm boot success or loaded code. The earlier dashboard list is a separate snapshot.")
            }
            if (!active.restoring) TextButton(onClick = { pending = active.copy(restoring = true) }) {
                Text("Plan restoration")
            }
            TextButton(onClick = { clearing = true }) { Text("Forget recovery plan") }
        }
    }
    approval?.let { request ->
        AlertDialog(
            onDismissRequest = { approval = null },
            title = { Text("${request.action} ${request.id} with root?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(if (request.target == DISABLED) "Create this module’s disable marker." else
                        "Remove this module’s disable marker. Its code may run with root at next boot.")
                    Text("Only proceed for a trusted module. A folder name cannot prove identity. Changes can affect startup. Keep an independent recovery method.")
                    Text("VictorRoot will request root for the change and again to check the result. It will not reboot.")
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && active == request && !failed, onClick = {
                    approval = null
                    if (!busy && active == request && !failed) {
                        busy = true
                        result = null
                        note = ""
                        log.record(Event.MODULE_REQUEST)
                        scope.launch {
                            try {
                                val ok = runInterruptible(Dispatchers.IO) {
                                    MarkerChange.apply(File(context.noBackupFilesDir, "module-recovery-v1"), request)
                                }
                                if (!ok) {
                                    note = "Change unconfirmed. Check access, pending updates and inventory. Verify markers before retrying."
                                    log.record(Event.MARKER_UNCONFIRMED)
                                } else {
                                    val list = runInterruptible(Dispatchers.IO) { scanModules() }
                                    val checked = request.verify(list?.let { moduleSnapshot(System.currentTimeMillis(), it) })
                                    result = checked
                                    log.record(if (checked.result == MarkerResult.MATCH) Event.MARKER_MATCH else Event.MARKER_UNCONFIRMED)
                                    note = "Refresh the dashboard scan to update the earlier list."
                                }
                            } finally {
                                busy = false
                            }
                        }
                    }
                }) { Text(request.action) }
            },
            dismissButton = { TextButton(onClick = { approval = null }) { Text("Cancel") } }
        )
    }
    if (note.isNotBlank()) Text(note)
    val next = pending
    if (next != null || clearing) AlertDialog(
        onDismissRequest = { pending = null; clearing = false },
        title = { Text(if (damaged) "Reset damaged plan?" else if (next == null) "Forget baseline?" else "${next.action} ${next.id}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(when {
                    damaged -> "Permanently erase the unreadable recovery plan only. This cannot restore modules. Your saved scan history will remain."
                    next == null -> "This deletes the saved recovery plan. It does not undo changes in your manager."
                    next.restoring -> "Switch the plan to the original marker. Verify the module is still the same before undoing the change."
                    else -> "Store the full folder and marker list privately until you forget this plan. This cannot restore deleted files or recover a phone that fails to boot."
                })
                Text("Saving or clearing a plan never changes module markers.")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                pending = null
                clearing = false
                showChoices = false
                if (next != null && !next.restoring && (scan != next.before || !eligibleBaseline(scan, System.currentTimeMillis()))) {
                    note = "Scan changed or expired. Scan again before planning."
                } else {
                    scope.launch { if (damaged) sync(reset = true) else sync(true, next) }
                }
            }) { Text(if (damaged) "Reset" else if (next == null) "Forget" else "Save plan") }
        },
        dismissButton = {
            TextButton(onClick = { pending = null; clearing = false }) { Text("Cancel") }
        }
    )
}
