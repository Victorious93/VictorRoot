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
import kotlinx.coroutines.delay

internal class LocalConsent(context: Context, private val log: ActivityLog) {
    private val prefs = context.getSharedPreferences("local_blocks", Context.MODE_PRIVATE)
    private var blocks by mutableStateOf(LocalAction.entries.filter { prefs.getBoolean(it.name, false) }.toSet())
    private var tick by mutableIntStateOf(0)
    fun blocked(action: LocalAction) = action in blocks

    private val policy = VictorPolicy { SystemClock.elapsedRealtime() }
    init {
        blocks.forEach { policy.setBlocked(it, true) }
    }

    private fun updateBlock(action: LocalAction) {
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

    fun ask(action: LocalAction, run: () -> Unit) {
        if (prompt != null) return
        message = ""
        if (policy.isBlocked(action)) {
            log.record(action.event(LocalEvent.BLOCKED))
            return
        }
        if (policy.remaining(action) > 0) {
            log.record(action.event(LocalEvent.REUSE))
            run()
        }
        else prompt = Prompt(policy.request(action), run)
    }

    private fun answer(item: Prompt, choice: Decision, timeout: Boolean = false) {
        if (prompt !== item) return
        prompt = null
        val accepted = policy.decide(item.request, choice)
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
                        ApprovalRows(true)
                        HorizontalDivider()
                        IdentityPanel()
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
        LaunchedEffect(prompt) {
            while (LocalAction.entries.any { policy.remaining(it) > 0 }) {
                delay(1000)
                tick++
            }
        }
        Text("VictorSU · Local approvals", style = MaterialTheme.typography.titleLarge)
        Text("Only these two buttons are covered. Your root manager still decides access. Timed approvals end when you leave System Center or recreate the screen.")
        ApprovalRows(false)
        if (message.isNotEmpty()) Text(message)
        prompt?.let { item ->
            LaunchedEffect(item) {
                delay(60_000)
                answer(item, Decision.DENY, timeout = true)
            }
            AlertDialog(
                onDismissRequest = { answer(item, Decision.DENY) },
                title = { Text(item.request.action.label + "?") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(when (item.request.action) {
                            LocalAction.UID -> "VictorRoot will request the numeric user ID through su."
                            LocalAction.MODULES -> "VictorRoot will request module folder names and marker states through su."
                        })
                        Text("A timed approval skips this local prompt for this action only. Every run still needs a tap. No module changes are authorized.")
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                            answer(item, Decision.FIFTEEN_MINUTES)
                        }) { Text("Allow for 15 minutes") }
                    }
                },
                confirmButton = { Button(onClick = { answer(item, Decision.ONCE) }) { Text("Allow once") } },
                dismissButton = { TextButton(onClick = { answer(item, Decision.DENY) }) { Text("Deny") } }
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
                    policy.revoke(action)
                    log.record(action.event(LocalEvent.REVOKED))
                    message = "Future taps require confirmation. An active command can still finish."
                    tick++
                }) { Text("Revoke · ${action.label}") }
            }
            if (detailed) OutlinedButton(onClick = { updateBlock(action) }) {
                Text((if (blocked(action)) "Unblock · " else "Block · ") + action.label)
            }
        }
    }
}
