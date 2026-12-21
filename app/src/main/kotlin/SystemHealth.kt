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

internal data class Reading(val label: String, val value: String, val signal: Signal = Signal.UNKNOWN)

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

internal fun systemHealth(context: Context): List<Reading> {
    val signals = mutableMapOf<String, Signal>()
    val battery by lazy {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }
    return listOf(
        reading("SELinux") {
            val mode = selinuxMode()
            signals["SELinux"] = when (mode) {
                "Enforcing" -> Signal.ENFORCING
                "Permissive" -> Signal.PERMISSIVE
                "Disabled" -> Signal.DISABLED
                else -> Signal.UNKNOWN
            }
            mode
        },
        reading("Battery") {
            val intent = battery
                ?: return@reading null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val percent = charge(level, scale)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val state = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                BatteryManager.BATTERY_STATUS_FULL -> "Full"
                else -> null
            }
            signals["Battery"] = batterySignal(level, scale, when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> true
                BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
                else -> null
            })
            listOfNotNull(percent, state).joinToString(" · ").ifEmpty { null }
        },
        reading("Battery temperature") {
            battery?.let { batteryTemperature(it.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)) }
        },
        reading("Bootloader lock") { BootField.LOCK.read() },
        reading("Verified Boot") { BootField.VERIFIED.read() },
        reading("Boot slot") { BootField.SLOT.read() },
        reading("Thermal stress") {
            if (Build.VERSION.SDK_INT < 29) "Requires Android 10+"
            else context.getSystemService(PowerManager::class.java)?.currentThermalStatus?.let { status ->
                signals["Thermal stress"] = when (status) {
                    0 -> Signal.NONE
                    1, 2 -> Signal.WARM
                    in 3..6 -> Signal.HOT
                    else -> Signal.UNKNOWN
                }
                thermal(status)
            }
        },
        reading("System RAM") {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return@reading null
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            capacity(info.availMem, info.totalMem)?.also {
                signals["System RAM"] = if (info.lowMemory) Signal.PRESSURE else Signal.NORMAL
            }
        },
        reading("App storage volume") {
            val stats = StatFs(context.filesDir.absolutePath)
            val available = stats.availableBytes
            val total = stats.totalBytes
            signals["App storage volume"] = storageSignal(available, total)
            capacity(available, total)
        }
    ).map { it.copy(signal = signals[it.label] ?: Signal.UNKNOWN) }
}

internal fun batteryTemperature(tenths: Int): String? =
    if (tenths in -500..1000) String.format(Locale.ROOT, "%.1f °C", tenths / 10.0) else null
