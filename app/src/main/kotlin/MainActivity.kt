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
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("VICTORIOUS   /   FRAMEWORK", color = mint, style = type.labelMedium)
        Text("VictorRoot", style = type.headlineLarge, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().background(Color(0xFF14332F), MaterialTheme.shapes.large)
            .padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("READ ONLY", color = mint, style = type.labelLarge)
            Text("Root access unverified", style = type.titleLarge)
            Text("This scan checks package names only. It never requests superuser access.")
            OutlinedButton(onClick = refresh, enabled = results != null) {
                Text(if (results == null) "Scanning…" else "Scan again")
            }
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
