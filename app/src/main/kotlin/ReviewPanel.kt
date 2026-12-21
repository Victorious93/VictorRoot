package com.victorious.victorroot

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Column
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
    var copyStatus by remember(time) { mutableStateOf("") }
    var failed by remember(time) { mutableStateOf(false) }
    val advice = readings.mapNotNull { row -> row.signal.advice?.let { row.label + " · " + it } }
    Text("Local review", style = MaterialTheme.typography.titleMedium)
    advice.forEach { Text(it) }
    if (advice.isEmpty()) Text("No recommendations from the available readings.")
    if (readings.any { it.signal == Signal.UNKNOWN }) Text("Some readings could not be assessed.")
    OutlinedButton(onClick = { copyStatus = ""; preview = report(time, readings); failed = false }) {
        Text("Preview diagnostic report")
    }
    if (failed) Text("Could not open sharing. Check available apps and try again.")
    preview?.let { body ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Review before sharing") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(body)
                    Text("Choose app shares this text. For an on-device explanation, copy it and paste into DroidCommand-AI’s Chat options under Explain a VictorRoot report. Your keyboard or clipboard manager may retain a copy.")
                    TextButton(onClick = {
                        val clip = ClipData.newPlainText("VictorRoot report", body)
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        copyStatus = try {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            if (clipboard == null) "Clipboard unavailable." else {
                                clipboard.setPrimaryClip(clip)
                                "Copied. Clear the clipboard after pasting."
                            }
                        } catch (_: SecurityException) {
                            "Clipboard access blocked."
                        }
                    }) { Text("Copy report") }
                    if (copyStatus.isNotEmpty()) Text(copyStatus)
                }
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
