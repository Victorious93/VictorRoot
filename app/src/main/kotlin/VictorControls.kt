package com.victorious.victorroot

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

internal class LocalConsent {
    private val policy = VictorPolicy { SystemClock.elapsedRealtime() }
    private class Prompt(val request: VictorPolicy.Request, val run: () -> Unit)
    private var prompt by mutableStateOf<Prompt?>(null)
    private var message by mutableStateOf("")

    fun ask(action: LocalAction, run: () -> Unit) {
        if (prompt != null) return
        message = ""
        if (policy.remaining(action) > 0) run()
        else prompt = Prompt(policy.request(action), run)
    }

    private fun answer(item: Prompt, choice: Decision) {
        if (prompt !== item) return
        prompt = null
        if (policy.decide(item.request, choice)) item.run()
        else message = "Request canceled or expired. No command sent."
    }

    @Composable
    fun Controls() {
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(prompt) {
            while (LocalAction.entries.any { policy.remaining(it) > 0 }) {
                delay(1000)
                tick++
            }
        }
        Text("VictorSU · Local approvals", style = MaterialTheme.typography.titleLarge)
        Text("Only these two buttons are covered. Your root manager still decides access. Timed approvals end when you leave System Center or recreate the screen.")
        for (action in LocalAction.entries) {
            val seconds = remember(tick, prompt, action) { (policy.remaining(action) + 999) / 1000 }
            if (seconds == 0L) Text("${action.label} · Ask each time")
            else {
                Text("${action.label} · ${seconds / 60}m ${seconds % 60}s remaining")
                TextButton(onClick = {
                    policy.revoke(action)
                    message = "Future taps require confirmation. An active command can still finish."
                    tick++
                }) { Text("Revoke · ${action.label}") }
            }
        }
        if (message.isNotEmpty()) Text(message)
        prompt?.let { item ->
            LaunchedEffect(item) {
                delay(60_000)
                answer(item, Decision.DENY)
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
}
