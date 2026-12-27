package com.victorious.victorroot

import android.os.SystemClock
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.*

internal class LocalConsent(private val context: Context, private val log: ActivityLog, private val refresh: () -> Unit) {
    private val prefs = context.getSharedPreferences("local_blocks", Context.MODE_PRIVATE)
    private var blocks by mutableStateOf(LocalAction.entries.filter { prefs.getBoolean(it.name, false) }.toSet())
    private var tick by mutableIntStateOf(0)
    fun blocked(action: LocalAction) = action in blocks

    private val identities = context.getSharedPreferences("identity_references", Context.MODE_PRIVATE)
    private var required by mutableStateOf(readRequirements { prefs.getString(it, null) })
    private var onceOnly by mutableStateOf(LocalAction.entries.filter {
        prefs.getBoolean("once_$it", false)
    }.toSet())
    private var checking by mutableStateOf(false)
    private var generation = 0

    private fun changeGuard(next: Map<LocalAction, String>) {
        required = next
        val edit = prefs.edit().remove("required_identity")
        LocalAction.entries.forEach { edit.putString(it.identityKey(), next[it]) }
        edit.apply()
        LocalAction.entries.forEach { policy.revoke(it) }
        generation++
        tick++
        message = ""
        log.record(Event.LOCAL_GUARD_CHANGED)
    }

    private val policy = VictorPolicy { SystemClock.elapsedRealtime() }
    init {
        onceOnly.forEach { policy.setOnceOnly(it, true) }
        blocks.forEach { policy.setBlocked(it, true) }
    }

    private fun blockAll() {
        generation++
        policy.blockAll()
        prompt = null
        reuse = null
        val changed = LocalAction.entries.filterNot { blocked(it) }
        blocks = LocalAction.entries.toSet()
        val edit = prefs.edit()
        blocks.forEach { edit.putBoolean(it.name, true) }
        edit.apply()
        changed.forEach { log.record(it.event(LocalEvent.OFF)) }
        message = "Both diagnostics blocked. Unblock each separately in Superuser."
        tick++
    }

    private fun updateBlock(action: LocalAction) {
        generation++
        val deny = !blocked(action)
        policy.setBlocked(action, deny)
        blocks = if (deny) blocks + action else blocks - action
        prefs.edit().putBoolean(action.name, deny).apply()
        log.record(action.event(if (deny) LocalEvent.OFF else LocalEvent.ASK))
        message = ""
        tick++
    }

    private class Prompt(val request: VictorPolicy.Request, val run: () -> Unit)
    private var prompt by mutableStateOf<Prompt?>(null)
    private var message by mutableStateOf("")

    private var reuse by mutableStateOf<Pair<LocalAction, () -> Unit>?>(null)

    private var scanned = false

    fun onScan(scan: Map<Manager, Status>): Boolean {
        scanned = true
        if (!policy.updateManagers(scan)) return true
        generation++
        prompt = null
        reuse = null
        tick++
        message = "Manager details changed. Local approvals cleared. Tap again to request access."
        log.record(Event.LOCAL_MANAGER_RESET)
        return false
    }

    private suspend fun verified(action: LocalAction): Boolean {
        val pkg = required[action]
        val before = generation
        checking = true
        val current = try {
            val fresh = withContext(Dispatchers.IO) { managerInventory(context.packageManager) }
            if (generation != before) return false
            if (!onScan(fresh)) {
                refresh()
                return false
            }
            if (pkg == null) return true
            withContext(Dispatchers.IO) { lookup(context, pkg) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            LocalAction.entries.forEach { policy.revoke(it) }
            tick++
            log.record(Event.LOCAL_GUARD_FAILED)
            message = "Could not verify manager details. Local approvals cleared."
            return false
        } finally { checking = false }
        if (generation != before) return false
        if (matchesReference(pkg, identities.getString(pkg, null), current)) return true
        LocalAction.entries.forEach { policy.revoke(it) }
        tick++
        log.record(Event.LOCAL_GUARD_FAILED)
        message = "Diagnostic canceled. Review the required app in Superuser · App identity."
        return false
    }

    fun ask(action: LocalAction, run: () -> Unit) {
        if (prompt != null || reuse != null || checking) return
        if (!scanned) {
            message = "Wait for the first manager scan, then tap again."
            return
        }
        message = ""
        if (policy.isBlocked(action)) {
            log.record(action.event(LocalEvent.BLOCKED))
            return
        }
        if (policy.remaining(action) > 0) {
            reuse = action to run
        }
        else prompt = Prompt(policy.request(action), run)
    }

    private suspend fun answer(item: Prompt, choice: Decision, timeout: Boolean = false) {
        if (prompt !== item) return
        prompt = null
        if (choice != Decision.DENY && !verified(item.request.action)) return
        val accepted = policy.decide(item.request, choice)
        tick++
        val kind = when {
            timeout -> LocalEvent.EXPIRED
            choice == Decision.DENY -> LocalEvent.DENIED
            !accepted -> LocalEvent.EXPIRED
            choice == Decision.ONCE -> LocalEvent.ONCE
            else -> LocalEvent.TIMED
        }
        log.record(item.request.action.event(kind))
        if (accepted) item.run()
        else message = "Request canceled or expired. No command sent."
    }

    @Composable
    fun OpenDashboard() {
        var open by remember { mutableStateOf(false) }
        TextButton(onClick = { open = true }) { Text("Superuser") }
        if (open) Dialog(onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding().padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Superuser", style = MaterialTheme.typography.headlineSmall)
                        TextButton(onClick = { open = false }) { Text("Close") }
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("VictorSU controls only the two diagnostic buttons below. Provider permissions, client checks, recovery and module changes are separate.")
                        Text("Blocks survive restarts. Unblocking returns to asking each time. Blocking or revoking cannot stop a command already running.")
                        OutlinedButton(
                            enabled = LocalAction.entries.any { !blocked(it) },
                            onClick = ::blockAll
                        ) { Text("Block both diagnostics") }
                        ApprovalRows(true)
                        HorizontalDivider()
                        RuleTransfer(DiagnosticRules(blocks, onceOnly, required), context.packageName) { rules ->
                            generation++
                            prompt = null
                            reuse = null
                            blocks = rules.blocks
                            onceOnly = rules.single
                            required = rules.packages
                            val edit = prefs.edit().remove("required_identity")
                            LocalAction.entries.forEach { action ->
                                policy.setBlocked(action, action in blocks)
                                policy.setOnceOnly(action, action in onceOnly)
                                edit.putBoolean(action.name, action in blocks)
                                    .putBoolean("once_$action", action in onceOnly)
                                    .putString(action.identityKey(), required[action])
                            }
                            edit.apply()
                            tick++
                            message = ""
                            log.record(Event.LOCAL_RULE_IMPORT)
                        }
                        HorizontalDivider()
                        IdentityPanel(required, ::changeGuard)
                        HorizontalDivider()
                        Text("Approval history", style = MaterialTheme.typography.titleLarge)
                        Text("Local decisions only. Provider results appear in Local activity. History shares the 40-event limit.")
                        val history = log.entries.filter { it.event.name.startsWith("LOCAL_") }
                        if (!log.enabled) {
                            Text("Logging is off. Enabling it records all local activity categories on this device.")
                            OutlinedButton(onClick = { log.toggle() }) { Text("Enable local activity") }
                        } else {
                            if (history.isEmpty()) Text("No local decisions recorded yet.")
                            val format = java.text.DateFormat.getDateTimeInstance()
                            history.forEach { Text("${format.format(java.util.Date(it.time))} · ${it.event.title}") }
                            Text("To clear all records or turn logging off, close this screen and choose Activity.")
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun Controls() {
        val scope = rememberCoroutineScope()
        if (checking) Text("Checking manager details and app identity…")
        reuse?.let { pending ->
            LaunchedEffect(pending) {
                val (action, run) = pending
                try {
                    if (verified(action)) {
                        if (policy.remaining(action) > 0 && !blocked(action)) {
                            log.record(action.event(LocalEvent.REUSE))
                            run()
                        } else message = "Approval expired or revoked. Tap again to request access."
                    }
                } finally { reuse = null }
            }
        }
        LaunchedEffect(prompt, checking) {
            while (LocalAction.entries.any { policy.remaining(it) > 0 }) {
                delay(1000)
                tick++
            }
        }
        Text("VictorSU · Local approvals", style = MaterialTheme.typography.titleLarge)
        Text("Only these two buttons are covered. Your root manager still decides access. Timed approvals end on a manager change, leaving System Center or screen recreation.")
        ApprovalRows(false)
        if (message.isNotEmpty()) Text(message)
        prompt?.let { item ->
            LaunchedEffect(item) {
                delay(60_000)
                answer(item, Decision.DENY, timeout = true)
            }
            fun choose(decision: Decision) {
                scope.launch { answer(item, decision) }
            }
            AlertDialog(
                onDismissRequest = { choose(Decision.DENY) },
                title = { Text(item.request.action.label + "?") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(when (item.request.action) {
                            LocalAction.UID -> "VictorRoot will request the numeric user ID through su."
                            LocalAction.MODULES -> "VictorRoot will request module folder names and marker states through su."
                        })
                        required[item.request.action]?.let { Text("Required app · $it") }
                        if (item.request.action in onceOnly) {
                            Text("Only one-time approval is enabled for this action.")
                        } else {
                        Text("A timed approval skips this local prompt for this action only. Every run still needs a tap. No module changes are authorized.")
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                            choose(Decision.FIFTEEN_MINUTES)
                        }) { Text("Allow for 15 minutes") }
                        }
                    }
                },
                confirmButton = { Button(onClick = { choose(Decision.ONCE) }) { Text("Allow once") } },
                dismissButton = { TextButton(onClick = { choose(Decision.DENY) }) { Text("Deny") } }
            )
        }
    }

    @Composable
    private fun ApprovalRows(detailed: Boolean) {
        for (action in LocalAction.entries) {
            val seconds = remember(tick, prompt, action) { (policy.remaining(action) + 999) / 1000 }
            if (blocked(action)) Text("${action.label} · Blocked")
            else if (seconds == 0L) Text("${action.label} · Ask each time")
            else {
                Text("${action.label} · ${seconds / 60}m ${seconds % 60}s remaining")
                TextButton(onClick = {
                    generation++
                    policy.revoke(action)
                    log.record(action.event(LocalEvent.REVOKED))
                    message = "Future taps require confirmation. An active command can still finish."
                    tick++
                }) { Text("Revoke · ${action.label}") }
            }
            required[action]?.let { Text("Required app · $it") }
            if (action in onceOnly) Text("One-time approvals only")
            if (detailed) TextButton(onClick = {
                val enable = action !in onceOnly
                generation++
                policy.setOnceOnly(action, enable)
                onceOnly = if (enable) onceOnly + action else onceOnly - action
                prefs.edit().putBoolean("once_$action", enable).apply()
                log.record(action.event(LocalEvent.REVOKED))
                tick++
            }) {
                Text(if (action in onceOnly) "Offer 15-minute approvals" else "Limit to one-time approvals")
            }
            if (detailed) OutlinedButton(onClick = { updateBlock(action) }) {
                Text((if (blocked(action)) "Unblock · " else "Block · ") + action.label)
            }
        }
    }
}
