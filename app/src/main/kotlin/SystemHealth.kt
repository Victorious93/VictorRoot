package com.victorious.victorroot

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import java.util.Locale

internal data class Reading(val label: String, val value: String)

internal fun reading(label: String, read: () -> String?): Reading {
    val value = try {
        read() ?: "Unavailable"
    } catch (_: SecurityException) {
        "Access blocked"
    } catch (_: RuntimeException) {
        "Unavailable"
    }
    return Reading(label, value)
}

internal fun charge(level: Int, scale: Int): String? =
    if (scale > 0 && level in 0..scale) "${level * 100L / scale}%" else null

internal fun capacity(available: Long, total: Long): String? {
    if (total <= 0 || available !in 0..total) return null
    val gib = 1073741824.0
    return String.format(Locale.getDefault(), "%.2f of %.2f GiB available", available / gib, total / gib)
}

internal fun thermal(status: Int): String? = when (status) {
    PowerManager.THERMAL_STATUS_NONE -> "None reported"
    PowerManager.THERMAL_STATUS_LIGHT -> "Light"
    PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
    PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
    PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
    PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
    PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
    else -> null
}

internal fun systemHealth(context: Context): List<Reading> = listOf(
    reading("SELinux") { selinuxMode() },
    reading("Battery") {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return@reading null
        val percent = charge(intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
        val state = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            else -> null
        }
        listOfNotNull(percent, state).joinToString(" · ").ifEmpty { null }
    },
    reading("Thermal stress") {
        if (Build.VERSION.SDK_INT < 29) "Requires Android 10+"
        else context.getSystemService(PowerManager::class.java)?.currentThermalStatus?.let(::thermal)
    },
    reading("System RAM") {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return@reading null
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        capacity(info.availMem, info.totalMem)
    },
    reading("App storage volume") {
        val stats = StatFs(context.filesDir.absolutePath)
        capacity(stats.availableBytes, stats.totalBytes)
    }
)
