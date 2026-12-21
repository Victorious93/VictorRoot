package com.victorious.victorroot

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun ReviewPanel(time: Long, readings: List<Reading>) {
    val context = LocalContext.current
    var preview by remember(time) { mutableStateOf<String?>(null) }
    var failed by remember(time) { mutableStateOf(false) }
    val advice = readings.mapNotNull { row -> row.signal.advice?.let { row.label + " · " + it } }
    Text("Local review", style = MaterialTheme.typography.titleMedium)
    advice.forEach { Text(it) }
    if (advice.isEmpty()) Text("No recommendations from the available readings.")
    if (readings.any { it.signal == Signal.UNKNOWN }) Text("Some readings could not be assessed.")
    OutlinedButton(onClick = { preview = report(time, readings); failed = false }) {
        Text("Preview diagnostic report")
    }
    if (failed) Text("Could not open sharing. Check available apps and try again.")
    preview?.let { body ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Review before sharing") },
            text = {
                Text("The app you choose will receive the text below. Choose DroidCommand-AI for a preview if installed.\n\n" + body,
                    modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    preview = null
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, body)
                    }
                    try {
                        context.startActivity(Intent.createChooser(send, "Share diagnostic report"))
                    } catch (_: ActivityNotFoundException) {
                        failed = true
                    } catch (_: SecurityException) {
                        failed = true
                    }
                }) { Text("Choose app") }
            }
        )
    }
}
