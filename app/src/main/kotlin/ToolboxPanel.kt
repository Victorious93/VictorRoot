package com.victorious.victorroot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

@Composable
internal fun ToolboxPanel(summary: (String?) -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf<ToolboxReport?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var expanded by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(revision) {
        summary(null)
        val data = runInterruptible(Dispatchers.IO) { scanToolbox(System.getenv("PATH")) }
        report = data
        summary("Last Toolbox scan · ${data.rows.count { it.visible.isNotEmpty() }} of ${data.rows.size} visible · ${data.findings.size} findings")
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Toolbox", style = MaterialTheme.typography.headlineMedium)
        Text("Read-only check of VictorRoot’s PATH and standard Android folders. A root shell may see different files. No commands run.")
        val data = report
        if (data == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${data.rows.count { it.visible.isNotEmpty() }} of ${data.rows.size} tools visible", style = MaterialTheme.typography.titleLarge)
                data.rows.take(2).forEach { row ->
                    Text(row.name + " · " + (row.visible.firstOrNull()?.path ?: "No visible executable"))
                }
                Text("${data.folders.size} folders checked · ${data.rows.count { it.conflict }} command conflicts")
                OutlinedButton(onClick = { report = null; expanded = null; revision++ }) { Text("Scan again") }
            }
        }
        Text("Doctor · PATH health", style = MaterialTheme.typography.titleLarge)
        if (data.folders.isEmpty()) Text("No searchable folders. Command availability remains unknown.")
        else if (data.findings.isEmpty()) Text("No issues found in the checked paths.")
        if (data.findings.isNotEmpty()) {
            Text("Review the paths below. Compare targets with your ROM or manager before changing files.")
            data.findings.take(12).forEach { Text("• $it") }
            if (data.findings.size > 12) Text("Showing the first 12 of ${data.findings.size} findings.")
        }
        Text("Command reference", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = query, onValueChange = { query = it.take(64) },
            label = { Text("Search commands") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (name in listOf("All", "Visible", "Unseen")) {
                FilterChip(selected = filter == name, onClick = { filter = name }, label = { Text(name) })
            }
        }
        val rows = data.rows.filter {
            it.name.contains(query.trim(), ignoreCase = true) &&
                (filter == "All" || (filter == "Visible") == it.visible.isNotEmpty())
        }
        if (rows.isEmpty()) Text("No matching tools.")
        for (row in rows) {
            val state = when {
                row.conflict -> "Multiple targets"
                row.visible.isEmpty() -> "Unseen"
                row.candidates.isEmpty() -> "Outside PATH"
                else -> "Visible"
            }
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    TextButton(onClick = { expanded = if (expanded == row.name) null else row.name }) {
                        Text(row.name + " · " + state)
                    }
                    Text(utilityGuide.getValue(row.name))
                    if (expanded == row.name) {
                        if (row.hits.isEmpty()) Text("No entry found in the checked folders.")
                        for (hit in row.hits) {
                            val origin = if (hit.onPath) "PATH" else "Standard folder"
                            Text("$origin · ${hit.state.name.lowercase()}", style = MaterialTheme.typography.labelLarge)
                            Text(hit.path)
                            if (hit.target != null && hit.target != hit.path) Text("→ " + hit.target)
                        }
                    }
                }
            }
        }
    }
}
