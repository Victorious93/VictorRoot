package com.victorious.victorroot

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** System Center card for the read-only root deep checks. Runs only on a tap; results stay in memory. */
@Composable
internal fun DeepChecksPanel() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var findings by remember { mutableStateOf<List<DeepFinding>?>(null) }
    Text("Deep checks", style = MaterialTheme.typography.titleLarge)
    Text(
        "One read-only root scan: verified boot, system checking, writable system partitions, setuid files, su copies, " +
            "root boot scripts and the hosts file. It changes nothing. Your root manager asks first. Results stay in memory.",
        color = Color(0xFFB1C4CF),
    )
    OutlinedButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            val result = runInterruptible(Dispatchers.IO) { Firewall.run(DeepChecks.SCRIPT) }
            findings = DeepChecks.read(result?.takeIf { it.first == 0 }?.second)
            busy = false
        }
    }) { Text(if (busy) "Checking…" else "Run deep checks") }
    findings?.forEach { f ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${f.title} · ${f.level.label}", fontWeight = FontWeight.Medium)
            Text(f.detail, color = Color(0xFFB1C4CF))
        }
    }
}
