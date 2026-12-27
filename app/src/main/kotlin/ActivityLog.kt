package com.victorious.victorroot

import android.content.SharedPreferences
import androidx.compose.runtime.*

internal enum class Event(val title: String) {
    LOCAL_RULE_IMPORT("Diagnostic restrictions imported · Approvals cleared"),
    LOCAL_MANAGER_RESET("Manager scan changed · Local approvals reset"),
    LOCAL_GUARD_FAILED("Identity check failed · Diagnostic canceled"),
    LOCAL_GUARD_CHANGED("Identity settings changed · Timed approvals cleared"),
    LOCAL_UID_ONCE("UID check · Allowed once"),
    LOCAL_UID_TIMED("UID check · Allowed for 15 minutes"),
    LOCAL_UID_DENIED("UID check · Denied or dismissed"),
    LOCAL_UID_EXPIRED("UID check · Prompt expired"),
    LOCAL_UID_REUSE("UID check · Used current approval"),
    LOCAL_UID_REVOKED("UID check · Revoked"),
    LOCAL_UID_BLOCKED("UID check · Blocked request"),
    LOCAL_UID_OFF("UID check · Blocked future requests"),
    LOCAL_UID_ASK("UID check · Returned to ask each time"),
    LOCAL_MODULES_ONCE("Module scan · Allowed once"),
    LOCAL_MODULES_TIMED("Module scan · Allowed for 15 minutes"),
    LOCAL_MODULES_DENIED("Module scan · Denied or dismissed"),
    LOCAL_MODULES_EXPIRED("Module scan · Prompt expired"),
    LOCAL_MODULES_REUSE("Module scan · Used current approval"),
    LOCAL_MODULES_REVOKED("Module scan · Revoked"),
    LOCAL_MODULES_BLOCKED("Module scan · Blocked request"),
    LOCAL_MODULES_OFF("Module scan · Blocked future requests"),
    LOCAL_MODULES_ASK("Module scan · Returned to ask each time"),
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


internal enum class LocalEvent { ONCE, TIMED, DENIED, EXPIRED, REUSE, REVOKED, BLOCKED, OFF, ASK }

internal fun LocalAction.event(kind: LocalEvent): Event = when (kind) {
    LocalEvent.ONCE -> if (this == LocalAction.UID) Event.LOCAL_UID_ONCE else Event.LOCAL_MODULES_ONCE
    LocalEvent.TIMED -> if (this == LocalAction.UID) Event.LOCAL_UID_TIMED else Event.LOCAL_MODULES_TIMED
    LocalEvent.DENIED -> if (this == LocalAction.UID) Event.LOCAL_UID_DENIED else Event.LOCAL_MODULES_DENIED
    LocalEvent.EXPIRED -> if (this == LocalAction.UID) Event.LOCAL_UID_EXPIRED else Event.LOCAL_MODULES_EXPIRED
    LocalEvent.REUSE -> if (this == LocalAction.UID) Event.LOCAL_UID_REUSE else Event.LOCAL_MODULES_REUSE
    LocalEvent.REVOKED -> if (this == LocalAction.UID) Event.LOCAL_UID_REVOKED else Event.LOCAL_MODULES_REVOKED
    LocalEvent.BLOCKED -> if (this == LocalAction.UID) Event.LOCAL_UID_BLOCKED else Event.LOCAL_MODULES_BLOCKED
    LocalEvent.OFF -> if (this == LocalAction.UID) Event.LOCAL_UID_OFF else Event.LOCAL_MODULES_OFF
    LocalEvent.ASK -> if (this == LocalAction.UID) Event.LOCAL_UID_ASK else Event.LOCAL_MODULES_ASK
}
