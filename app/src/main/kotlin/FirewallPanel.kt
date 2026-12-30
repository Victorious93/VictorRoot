package com.victorious.victorroot

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

private const val PREFS = "firewall"
private const val KEY_BLOCKED = "blocked_packages"

/**
 * Firewall tab: tick apps to cut them off the internet, then Apply. Every root step runs only on a tap, through the
 * root manager's own prompt. The ticked list is saved so it can be applied again after a restart, which clears the
 * rules. Not run on a device.
 */
@Composable
internal fun FirewallPanel() {
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<FirewallApp>?>(null) }
    var chosen by remember { mutableStateOf(prefs.getStringSet(KEY_BLOCKED, emptySet()).orEmpty().toSet()) }
    var state by remember { mutableStateOf<FirewallState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    fun work(label: String, block: suspend () -> String) {
        if (busy) return
        busy = true
        status = label
        scope.launch {
            status = try { block() } finally { busy = false }
        }
    }

    suspend fun refreshState(): FirewallState? = runInterruptible(Dispatchers.IO) {
        Firewall.run(Firewall.READ)?.takeIf { it.first == 0 }?.let { Firewall.parseState(it.second) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Firewall", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Blocks the internet for the apps you tick, with root. VictorRoot keeps its rules in its own chain " +
                "($FIREWALL_CHAIN_LABEL) for IPv4 and IPv6. Restarting the phone clears them; Remove all rules clears them now. " +
                "Your root manager asks before each step.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = {
                work("Asking root for the app list…") {
                    val r = runInterruptible(Dispatchers.IO) { Firewall.run(Firewall.LIST) }
                    val list = r?.takeIf { it.first == 0 }?.let { Firewall.parseApps(it.second) }
                    apps = list
                    state = refreshState()
                    if (list == null) "Couldn't read the app list. Root may have been denied." else "${list.size} apps you installed."
                }
            }) { Text("Load apps") }
            OutlinedButton(enabled = !busy, onClick = {
                work("Reading the rules…") {
                    state = refreshState()
                    state?.let { "Rules read." } ?: "Couldn't read the rules. Root may have been denied."
                }
            }) { Text("Check rules") }
        }
        status?.let { Text(it) }
        state?.let { s ->
            Text(
                when {
                    !s.hooked -> "No VictorRoot firewall rules are active."
                    s.blockedUids.isEmpty() -> "The firewall is on but blocks no app."
                    else -> "Blocking ${s.blockedUids.size} app${if (s.blockedUids.size == 1) "" else "s"} right now."
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }
        val list = apps
        if (list != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    if (list.isEmpty()) Text("No apps found.")
                    list.forEach { app ->
                        val active = state?.blockedUids?.contains(app.uid) == true
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(checked = app.packageName in chosen, enabled = !busy, onCheckedChange = { on ->
                                chosen = if (on) chosen + app.packageName else chosen - app.packageName
                                prefs.edit().putStringSet(KEY_BLOCKED, chosen).apply()
                            })
                            Column(Modifier.weight(1f)) {
                                Text(app.packageName)
                                Text(if (active) "Blocked now" else "Allowed now", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy, onClick = {
                    val uids = list.filter { it.packageName in chosen }.map { it.uid }
                    work("Applying rules…") {
                        val ok = runInterruptible(Dispatchers.IO) { Firewall.run(Firewall.applyScript(uids))?.first == 0 }
                        state = refreshState()
                        if (ok) "Blocking ${uids.size} app${if (uids.size == 1) "" else "s"}." else "The rules weren't fully applied. Tap Remove all rules to clear any that were set."
                    }
                }) { Text("Apply") }
                OutlinedButton(enabled = !busy, onClick = {
                    work("Removing rules…") {
                        val ok = runInterruptible(Dispatchers.IO) { Firewall.run(Firewall.CLEAR)?.first == 0 }
                        state = refreshState()
                        if (ok) "All VictorRoot firewall rules removed. Your ticks are kept." else "Couldn't remove the rules. Restarting the phone clears them."
                    }
                }) { Text("Remove all rules") }
            }
        }
    }
}

private const val FIREWALL_CHAIN_LABEL = Firewall.CHAIN
