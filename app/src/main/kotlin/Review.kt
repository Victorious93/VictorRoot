package com.victorious.victorroot

import java.time.Instant

internal enum class Signal(val label: String, val advice: String? = null) {
    UNKNOWN("Unavailable"),
    LOW("20% or less, not charging", "Charge before starting a long task."),
    POWER("20% or less, charging", "Wait for more charge before a long task."),
    ABOVE("Above 20%"),
    HOT("Severe or higher", "Pause demanding tasks and recheck thermal stress."),
    WARM("Light or moderate", "Monitor thermal stress during heavy workloads."),
    NONE("No thermal stress reported"),
    ENFORCING("Enforcing"),
    PERMISSIVE("Permissive", "Check whether this SELinux mode is expected for your build."),
    DISABLED("Disabled", "Review the SELinux configuration with your ROM maintainer."),
    PRESSURE("Android reports low memory", "Pause memory-intensive jobs and rescan."),
    NORMAL("No low-memory flag"),
    TIGHT("Less than 1 GiB available", "Review storage before downloading models or updates."),
    SPACE("At least 1 GiB available")
}

internal fun batterySignal(level: Int, scale: Int, charging: Boolean?): Signal = when {
    scale <= 0 || level !in 0..scale -> Signal.UNKNOWN
    level * 100L > scale * 20L -> Signal.ABOVE
    charging == true -> Signal.POWER
    charging == false -> Signal.LOW
    else -> Signal.UNKNOWN
}

internal fun storageSignal(available: Long, total: Long): Signal = when {
    total <= 0 || available !in 0..total -> Signal.UNKNOWN
    available < 1073741824L -> Signal.TIGHT
    else -> Signal.SPACE
}

// Only fixed labels and categories may cross the sharing boundary.
internal fun report(time: Long, readings: List<Reading>): String = buildString {
    appendLine("VictorRoot · System health")
    appendLine("Scan time (UTC) " + Instant.ofEpochMilli(time))
    for (name in listOf("Battery", "Thermal stress", "System RAM", "App storage volume", "SELinux")) {
        val signal = readings.singleOrNull { it.label == name }?.signal ?: Signal.UNKNOWN
        appendLine("$name · ${signal.label}")
        signal.advice?.let { appendLine("  $it") }
    }
    append("Snapshot only. Unavailable readings cannot be assessed.")
}
