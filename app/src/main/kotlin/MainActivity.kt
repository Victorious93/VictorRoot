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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val mint = Color(0xFF79E6C0)
private val muted = Color(0xFFB1C4CF)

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
        setContent {
            val results by produceState<Map<Manager, Status>?>(null, generation) {
                value = null
                value = withContext(Dispatchers.IO) { inventory(::lookup) }
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = Color(0xFF0B121B))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Dashboard(results) { generation++ }
                }
            }
        }
    }
}

@Composable
private fun Dashboard(results: Map<Manager, Status>?, refresh: () -> Unit) {
    val type = MaterialTheme.typography
    val scope = rememberCoroutineScope()
    // null = never checked this session; the check only runs on a tap.
    var rootCheck by remember { mutableStateOf<RootCheck?>(null) }
    var checking by remember { mutableStateOf(false) }
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("VICTORIOUS   /   FRAMEWORK", color = mint, style = type.labelMedium)
        Text("VictorRoot", style = type.headlineLarge, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().background(Color(0xFF14332F), MaterialTheme.shapes.large)
            .padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("ROOT ACCESS", color = mint, style = type.labelLarge)
            Text(rootTitle(rootCheck, checking), style = type.titleLarge)
            Text(rootDetail(rootCheck, checking))
            Button(enabled = !checking, onClick = {
                checking = true
                scope.launch {
                    rootCheck = withContext(Dispatchers.IO) { checkRoot(systemLauncher) }
                    checking = false
                }
            }) { Text(if (checking) "Waiting for your root manager…" else "Check root access") }
        }
        Text("Package scan", style = type.titleLarge)
        Text("Checks package names only. It never requests superuser access.", color = muted)
        OutlinedButton(onClick = refresh, enabled = results != null) {
            Text(if (results == null) "Scanning…" else "Scan again")
        }
        Text("Manager apps", style = type.titleLarge)
        Text("Hidden or renamed apps may be missing. Shizuku can also run through ADB.", color = muted)
        results?.forEach { (manager, status) ->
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
        Text("Device", style = type.titleLarge)
        Text("${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
        Text("Security patch  ${Build.VERSION.SECURITY_PATCH}\nKernel  ${System.getProperty("os.version", "Unknown")}\nABI  ${Build.SUPPORTED_ABIS.joinToString()}", color = muted)
    }
}

private fun rootTitle(check: RootCheck?, checking: Boolean) = when {
    checking -> "Checking…"
    check == null -> "Root access unverified"
    check == RootCheck.Granted -> "Root access granted"
    check == RootCheck.Denied -> "Root access denied"
    check == RootCheck.Unavailable -> "su not available"
    check == RootCheck.TimedOut -> "No answer from su"
    else -> "Check failed"
}

private fun rootDetail(check: RootCheck?, checking: Boolean) = when {
    checking -> "Your root manager may show a prompt. VictorRoot waits up to ${ROOT_CHECK_TIMEOUT_MS / 1000} seconds."
    check == null -> "Tap to ask su once for your user ID. Your root manager may show a prompt. Nothing runs until you tap."
    check == RootCheck.Granted -> "su reported user ID 0 for this one check. VictorRoot keeps no root session open."
    check == RootCheck.Denied -> "su ran but refused. Your root manager may have denied VictorRoot or remembered an earlier denial."
    check == RootCheck.Unavailable -> "Android could not start an su binary for this app. The device may not be rooted, or su is hidden from apps."
    check == RootCheck.TimedOut -> "su did not answer within ${ROOT_CHECK_TIMEOUT_MS / 1000} seconds, so the check was stopped."
    check is RootCheck.Failed -> check.reason
    else -> ""
}
