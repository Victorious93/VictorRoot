package com.victorious.victorroot

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val mint = Color(0xFF79E6C0)
private val muted = Color(0xFFB1C4CF)

private data class Scan(val managers: Map<Manager, Status>, val health: List<Reading>, val time: Long = System.currentTimeMillis())

class MainActivity : ComponentActivity() {
    private var generation by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        generation++
    }

    @Suppress("DEPRECATION")
    private fun lookup(id: String): Status = try {
        Status.Visible(packageManager.getPackageInfo(id, 0).versionName)
    } catch (_: PackageManager.NameNotFoundException) {
        Status.Unseen
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val log = ActivityLog.get(this)
        setContent {
            val results by produceState<Scan?>(null, generation) {
                value = null
                value = withContext(Dispatchers.IO) {
                    Scan(inventory(::lookup), systemHealth(applicationContext))
                }
                log.record(Event.SCAN)
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = Color(0xFF0B121B))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    var install by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                    Column(Modifier.safeDrawingPadding()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FilterChip(selected = !install, onClick = { install = false }, label = { Text("System Center") })
                            FilterChip(selected = install, onClick = { install = true }, label = { Text("Root installer") })
                        }
                        Box(Modifier.weight(1f)) {
                            if (install) Installer() else Dashboard(results, log) { generation++ }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Dashboard(results: Scan?, log: ActivityLog, refresh: () -> Unit) {
    val type = MaterialTheme.typography
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("VICTORIOUS   /   FRAMEWORK", color = mint, style = type.labelMedium)
        Text("VictorRoot", style = type.headlineLarge, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().background(Color(0xFF14332F), MaterialTheme.shapes.large)
            .padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RootPanel(log)
        }
        Text("System health", style = type.titleLarge)
        Text("Snapshot from Android at the last scan. Thermal stress reflects system reports, not a temperature reading.", color = muted)
        results?.health?.forEach { item ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(item.label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Text(item.value, Modifier.weight(1f), color = muted)
            }
        }
        OutlinedButton(onClick = refresh, enabled = results != null) {
            Text(if (results == null) "Scanning…" else "Scan again")
        }
        results?.let { ReviewPanel(it.time, it.health, log) }
        HistoryPanel(results?.let { scan ->
            Snapshot(scan.time, scan.health.associate { it.label to it.value } + mapOf(
                "Kernel" to (System.getProperty("os.version")?.take(128)?.ifBlank { null } ?: "Unavailable"),
                "Security patch" to Build.VERSION.SECURITY_PATCH.ifBlank { "Unavailable" }
            ))
        }, modules = false)
        Text("Manager apps", style = type.titleLarge)
        Text("Package visibility cannot identify the active root provider. Hidden or renamed apps may be missing. Shizuku can also run through ADB.", color = muted)
        results?.managers?.forEach { (manager, status) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(manager.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Text(when (status) {
                    is Status.Visible -> status.version?.take(30)?.let { "Visible · $it" } ?: "Visible"
                    Status.Unseen -> "Not visible"
                    Status.Restricted -> "Check blocked"
                }, Modifier.weight(1f), color = if (status is Status.Visible) mint else muted)
            }
            HorizontalDivider(color = Color(0xFF273542))
        }
        ClientPanel(log)
        ModulePanel(log, results?.managers)
        ActivityPanel(log)
        Text("Device", style = type.titleLarge)
        Text("${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
        Text("Security patch  ${Build.VERSION.SECURITY_PATCH}\nKernel  ${System.getProperty("os.version", "Unknown")}\nABI  ${Build.SUPPORTED_ABIS.joinToString()}", color = muted)
    }
}

@Composable
private fun RootPanel(log: ActivityLog) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<CheckResult?>(null) }
    Text("SUPERUSER CHECK", color = mint, style = MaterialTheme.typography.labelLarge)
    Text(if (busy) "Waiting for su…" else result?.title ?: "Root access unverified",
        style = MaterialTheme.typography.titleLarge)
    Text("Runs only id -u through su. Your manager may prompt or remember access. Choose a one-time grant if available.")
    Button(enabled = !busy, onClick = {
        if (!busy) {
            busy = true
            log.record(Event.ROOT_REQUEST)
            result = null
            scope.launch {
                try {
                    val outcome = runInterruptible(Dispatchers.IO) { checkRoot() }
                    result = outcome
                    log.record(outcome.event())
                } finally {
                    busy = false
                }
            }
        }
    }) { Text(if (busy) "Checking…" else "Check root access") }
}

@Composable
private fun ModulePanel(log: ActivityLog, managers: Map<Manager, Status>?) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var scannedAt by remember { mutableLongStateOf(0L) }
    var attempted by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<ModuleList?>(null) }
    Text("Root modules", style = MaterialTheme.typography.titleLarge)
    Text("Requests root separately to list up to 32 module folders and check disable and removal markers. Your manager may remember access.", color = muted)
    OutlinedButton(enabled = !busy, onClick = {
        if (!busy) {
            busy = true
            log.record(Event.MODULE_REQUEST)
            attempted = true
            snapshot = null
            scope.launch {
                try {
                    val observed = runInterruptible(Dispatchers.IO) { scanModules() }
                    snapshot = observed
                    log.record(when {
                        observed == null -> Event.MODULE_UNKNOWN
                        observed.incomplete -> Event.MODULE_PARTIAL
                        else -> Event.MODULE_READ
                    })
                    scannedAt = System.currentTimeMillis()
                } finally {
                    busy = false
                }
            }
        }
    }) { Text(if (busy) "Reading folders…" else "Scan modules with root") }
    val last = snapshot
    when {
        busy -> Text("Waiting for access for up to 20 seconds.")
        last != null -> {
            Text("Last scan · ${last.rows.size} listed", color = mint)
            if (last.incomplete) Text("Partial list. Some entries were skipped or exceeded the limit.")
            last.rows.forEach { Text(it) }
            Text("Folder markers do not prove a module loaded. Scan again after changes.", color = muted)
            TextButton(onClick = { snapshot = null; attempted = false }) { Text("Clear list") }
        }
        attempted -> Text("Module access unverified. Permission, timeout or an unavailable folder may prevent a scan.")
    }
    val observed = last?.let { moduleSnapshot(scannedAt, it) }
    HistoryPanel(observed, modules = true)
    ModulePlanPanel(observed, managers, log)
}
