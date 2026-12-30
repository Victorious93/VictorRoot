package com.victorious.victorroot

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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

private data class Scan(val managers: Map<Manager, Status>, val health: List<Reading>, val frameworks: Map<Manager, Status>, val time: Long = System.currentTimeMillis())

@Suppress("DEPRECATION")
private fun packageStatus(packageManager: PackageManager, id: String): Status =
    try {
        packageManager.getPackageInfo(id, 0).let { Status.Visible(it.versionName, it.lastUpdateTime) }
    } catch (_: PackageManager.NameNotFoundException) {
        Status.Unseen
    }

internal fun managerInventory(packageManager: PackageManager) = inventory { packageStatus(packageManager, it) }

class MainActivity : ComponentActivity() {
    private var generation by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        generation++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val log = ActivityLog.get(this)
        setContent {
            val results by produceState<Scan?>(null, generation) {
                value = null
                value = withContext(Dispatchers.IO) {
                    Scan(managerInventory(packageManager), systemHealth(applicationContext),
                        frameworkInventory { packageStatus(packageManager, it) })
                }
                log.record(Event.SCAN)
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = Color(0xFF0B121B))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Dashboard(results, log) { generation++ }
                }
            }
        }
    }
}

@Composable
private fun Dashboard(results: Scan?, log: ActivityLog, refresh: () -> Unit) {
    val type = MaterialTheme.typography
    var reviews by remember { mutableStateOf(emptyList<com.victorious.extensions.Manifest>()) }
    var tools by remember { mutableStateOf<String?>(null) }
    var moduleCount by remember { mutableStateOf<Int?>(null) }
    var evidence by remember { mutableStateOf(emptyMap<EvidenceKind, Observation>()) }
    LaunchedEffect(results) {
        evidence = invalidateChangedManagers(evidence, results?.managers)
        if (evidence[EvidenceKind.MODULES]?.stale == true) moduleCount = null
    }
    fun record(kind: EvidenceKind, value: String) {
        evidence = observe(evidence, kind, value, System.currentTimeMillis(), results?.managers)
    }
    var tab by rememberSaveable { mutableStateOf("System Center") }
    var method by rememberSaveable { mutableStateOf(RootMethod.MAGISK) }
    var fromProviders by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = tab != "System Center") {
        tab = if (tab == "Root installer" && fromProviders) "Providers" else "System Center"
        fromProviders = false
    }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val positions = remember { mutableMapOf<String, Int>() }
    fun anchor(name: String) = Modifier.onGloballyPositioned {
        positions[name] = it.positionInParent().y.toInt()
    }
    Column(Modifier.safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("VictorRoot", style = type.headlineSmall, fontWeight = FontWeight.Bold)
            Text("v${BuildConfig.VERSION_NAME}", color = mint, style = type.labelLarge)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (name in listOf("System Center", "Providers", "Root installer", "Toolbox", "Firewall", "Extensions", "Discover")) {
                FilterChip(selected = tab == name, onClick = {
                    fromProviders = false
                    tab = name
                }, label = { Text(name) })
            }
        }
        if (tab == "Discover") {
            DiscoverPanel()
            return@Column
        }
        if (tab == "Firewall") {
            FirewallPanel()
            return@Column
        }
        if (tab == "Toolbox") {
            ToolboxPanel { tools = it }
            return@Column
        }
        if (tab == "Extensions") {
            ExtensionDashboard(reviews, { reviews = it }, tools, moduleCount,
                results?.managers?.values?.count { it is Status.Visible }) { tab = it }
            return@Column
        }
        if (tab == "Providers") {
            Providers(results?.managers, log) {
                method = it
                fromProviders = true
                tab = "Root installer"
            }
            return@Column
        }
        if (tab == "Root installer") {
            Installer(method)
            return@Column
        }
        val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
        val consent = remember { LocalConsent(context, log, refresh) }
        LaunchedEffect(results) { results?.let { consent.onScan(it.managers) } }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            consent.OpenDashboard()
            for (name in listOf("Access", "Health", "Managers", "Modules", "Activity", "Device")) {
                TextButton(onClick = {
                    positions[name]?.let { y -> scope.launch { scroll.animateScrollTo(y) } }
                }) { Text(name) }
            }
        }
        HorizontalDivider(color = Color(0xFF273542))
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Spacer(Modifier.height(2.dp))
            Column(anchor("Access").fillMaxWidth().background(Color(0xFF14332F), MaterialTheme.shapes.large)
                .padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RootPanel(log, consent) { record(EvidenceKind.PRIVILEGE, it.title) }
            }
            Column(anchor("VictorSU"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                consent.Controls()
            }
            Text("System health", anchor("Health"), style = type.titleLarge)
            Text("Battery temperature and system thermal stress are separate readings. Boot values come from Android properties and may be hidden. They do not verify device integrity.", color = muted)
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
            DoctorPanel(results?.managers, results?.health, results?.time)
            DeepChecksPanel()
            HistoryPanel(results?.let { scan ->
                Snapshot(scan.time, scan.health.associate { it.label to it.value } + mapOf(
                    "Kernel" to (System.getProperty("os.version")?.take(128)?.ifBlank { null } ?: "Unavailable"),
                    "Security patch" to Build.VERSION.SECURITY_PATCH.ifBlank { "Unavailable" }
                ))
            }, modules = false)
            Text("Manager apps", anchor("Managers"), style = type.titleLarge)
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
            ClientPanel(log) { record(EvidenceKind.CLIENT, it.family.label + (it.version?.let { v -> " · version $v" } ?: "")) }
            EvidencePanel(evidence, results?.managers, results?.time)
            Text("Framework manager apps", style = MaterialTheme.typography.titleMedium)
            if (results == null) {
                Text("Checking this profile…")
            } else {
                Text("Package scan · ${java.util.Date(results.time)}", color = muted)
                results.frameworks.forEach { (app, status) ->
                    Text("${app.name} · ${frameworkLabel(status)}")
                    Text(app.id, color = muted)
                }
                Text("Package names alone cannot verify the publisher, a running framework or patched apps. Hidden or embedded managers may be missing.")
            }
            Column(anchor("Modules"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ModulePanel(log, results?.managers, consent) {
                    moduleCount = it
                    if (it != null) record(EvidenceKind.MODULES, "$it folders in a complete scan")
                }
            }
            Column(anchor("Activity"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ActivityPanel(log)
            }
            Text("Device", anchor("Device"), style = type.titleLarge)
            Text("${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
            Text("Security patch  ${Build.VERSION.SECURITY_PATCH}\nKernel  ${System.getProperty("os.version", "Unknown")}\nABI  ${Build.SUPPORTED_ABIS.joinToString()}", color = muted)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun RootPanel(log: ActivityLog, consent: LocalConsent, onResult: (CheckResult) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<CheckResult?>(null) }
    Text("SUPERUSER CHECK", color = mint, style = MaterialTheme.typography.labelLarge)
    Text(if (busy) "Waiting for su…" else result?.title ?: "Root access unverified",
        style = MaterialTheme.typography.titleLarge)
    Text("Runs only id -u through su. Your manager may prompt or remember access. Choose a one-time grant if available.")
    Button(enabled = !busy && !consent.blocked(LocalAction.UID), onClick = {
        consent.ask(LocalAction.UID) {
            if (!busy) {
                busy = true
                log.record(Event.ROOT_REQUEST)
                result = null
                scope.launch {
                    try {
                        val outcome = runInterruptible(Dispatchers.IO) { checkRoot() }
                        result = outcome
                        onResult(outcome)
                        log.record(outcome.event())
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }) { Text(if (busy) "Checking…" else if (consent.blocked(LocalAction.UID)) "UID check blocked in Superuser" else "Check root access") }
}

@Composable
private fun ModulePanel(log: ActivityLog, managers: Map<Manager, Status>?, consent: LocalConsent, count: (Int?) -> Unit) {
    LaunchedEffect(consent.blocked(LocalAction.MODULES)) {
        if (consent.blocked(LocalAction.MODULES)) count(null)
    }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var scannedAt by remember { mutableLongStateOf(0L) }
    var attempted by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<ModuleList?>(null) }
    ModificationGuide()
    Text("Root modules", style = MaterialTheme.typography.titleLarge)
    Text("Requests root separately to list up to 32 module folders and check disable and removal markers. Your manager may remember access.", color = muted)
    OutlinedButton(enabled = !busy && !consent.blocked(LocalAction.MODULES), onClick = {
        consent.ask(LocalAction.MODULES) {
            if (!busy) {
                busy = true
                log.record(Event.MODULE_REQUEST)
                attempted = true
                snapshot = null
                count(null)
                scope.launch {
                    try {
                        val observed = runInterruptible(Dispatchers.IO) { scanModules() }
                        snapshot = observed
                        if (!consent.blocked(LocalAction.MODULES)) count(observed?.takeUnless { it.incomplete }?.rows?.size)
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
        }
    }) { Text(if (busy) "Reading folders…" else if (consent.blocked(LocalAction.MODULES)) "Scan blocked in Superuser" else "Scan modules with root") }
    val last = snapshot
    when {
        busy -> Text("Waiting for access for up to 20 seconds.")
        last != null -> {
            Text("Last scan · ${last.rows.size} listed", color = mint)
            if (last.incomplete) Text("Partial list. Some entries were skipped or exceeded the limit.")
            Text("Vector-V folder · ${last.vectorFolder} · ${java.util.Date(scannedAt)}")
            last.rows.forEach { Text(it) }
            Text("Folder markers do not prove a module loaded. Scan again after changes.", color = muted)
            TextButton(onClick = { snapshot = null; count(null); attempted = false }) { Text("Clear list") }
        }
        attempted -> Text("Module access unverified. Permission, timeout or an unavailable folder may prevent a scan.")
    }
    val observed = last?.let { moduleSnapshot(scannedAt, it) }
    HistoryPanel(observed, modules = true)
    ModulePlanPanel(observed, managers, log)
    ArchivePanel(observed)
}

@Composable
private fun ModificationGuide() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var system by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Close modification guide" else "Compare modification options")
    }
    if (!expanded) return
    val sdk = android.os.Build.VERSION.SDK_INT
    Text("Modification Center · Android API $sdk", style = MaterialTheme.typography.titleMedium)
    Text("Offline guidance only. Root, Zygisk and module compatibility remain unverified.")
    TextButton(onClick = { system = !system }) {
        Text(if (system) "Show one app without root" else "Show system modifications")
    }
    Text(if (system) "System modifications" else "One app without root", style = MaterialTheme.typography.titleSmall)
    Text(modificationAdvice(sdk, system))
}
