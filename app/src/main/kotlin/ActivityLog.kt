package com.victorious.victorroot

import android.content.SharedPreferences
import androidx.compose.runtime.*

internal enum class Event(val title: String) {
    SCAN("Dashboard scan completed"),
    VERSION_REQUEST("Version check requested"),
    VERSION_MATCH("Recognized client family"),
    VERSION_UNKNOWN("Client family unverified"),
    ROOT_REQUEST("UID check requested"),
    ROOT_OK("UID 0 returned"),
    ROOT_DENIED("UID check denied"),
    ROOT_TIMEOUT("UID check timed out"),
    ROOT_UNKNOWN("UID unverified"),
    MODULE_REQUEST("Module scan requested"),
    MODULE_READ("Module list read"),
    MODULE_PARTIAL("Partial module list"),
    MODULE_UNKNOWN("Module access unverified"),
    PREVIEW("Report preview opened"),
    DIRECT("DroidCommand preview launch requested"),
    BLOCKED("Report launch unavailable"),
    CHOOSER("Share chooser requested"),
    PLAN_SAVED("Recovery plan saved"),
    PLAN_CLEARED("Recovery plan forgotten"),
    MARKER_MATCH("Module markers matched the plan"),
    MARKER_UNCONFIRMED("Module markers unconfirmed"),
    COPIED("Report copied")
}

internal data class LogEntry(val time: Long, val event: Event)
internal const val MAX_EVENTS = 40

internal fun decodeEvents(value: String): List<LogEntry> =
    value.lineSequence().mapNotNull { line ->
        val time = line.substringBefore(':').toLongOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
        val event = Event.entries.firstOrNull { it.name == line.substringAfter(':') } ?: return@mapNotNull null
        LogEntry(time, event)
    }.take(MAX_EVENTS).toList()

internal fun encodeEvents(entries: List<LogEntry>): String =
    entries.take(MAX_EVENTS).joinToString("\n") { "${it.time}:${it.event.name}" }

// Main-thread state. The private preferences file contains no command or report text.
internal class ActivityLog private constructor(private val prefs: SharedPreferences) {
    companion object {
        private var instance: ActivityLog? = null

        fun get(context: android.content.Context): ActivityLog = instance ?: ActivityLog(
            context.applicationContext.getSharedPreferences("local_activity", android.content.Context.MODE_PRIVATE)
        ).also { instance = it }
    }

    var enabled by mutableStateOf(prefs.getBoolean("enabled", false))
        private set
    var entries by mutableStateOf(if (enabled) decodeEvents(prefs.getString("events", "").orEmpty()) else emptyList())
        private set

    fun toggle() {
        enabled = !enabled
        if (!enabled) entries = emptyList()
        prefs.edit().clear().putBoolean("enabled", enabled).apply()
    }

    fun clear() {
        entries = emptyList()
        prefs.edit().remove("events").apply()
    }

    fun record(event: Event) {
        if (!enabled) return
        entries = (listOf(LogEntry(System.currentTimeMillis(), event)) + entries).take(MAX_EVENTS)
        prefs.edit().putString("events", encodeEvents(entries)).apply()
    }
}

internal fun CheckResult.event(): Event = when (this) {
    CheckResult.GRANTED -> Event.ROOT_OK
    CheckResult.DENIED -> Event.ROOT_DENIED
    CheckResult.TIMEOUT -> Event.ROOT_TIMEOUT
    else -> Event.ROOT_UNKNOWN
}
