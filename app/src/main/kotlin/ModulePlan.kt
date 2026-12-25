package com.victorious.victorroot

import java.io.File

internal const val PRESENT = "Present"
internal const val DISABLED = "Disable marker"
private val moduleId = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")

internal data class ModulePlan(val before: Snapshot, val id: String, val restoring: Boolean = false) {
    init {
        require(before.values.size in 1..32 && before.values.keys.all { moduleId.matches(it) })
        require(before.values.values.all { it == PRESENT || it == DISABLED })
        require(id in before.values)
    }

    val original get() = before.values.getValue(id)
    val target get() = if (restoring) original else if (original == PRESENT) DISABLED else PRESENT
    val action get() = if (target == DISABLED) "Disable" else "Enable"

    fun check(after: Snapshot?): MarkerResult {
        if (after == null || after.time <= before.time) return MarkerResult.UNKNOWN
        if (after.values.keys != before.values.keys ||
            before.values.any { (key, value) -> key != id && after.values[key] != value }) {
            return MarkerResult.DRIFT
        }
        return when (after.values[id]) {
            target -> MarkerResult.MATCH
            PRESENT, DISABLED -> MarkerResult.UNCHANGED
            else -> MarkerResult.UNKNOWN
        }
    }
}

internal enum class MarkerResult { MATCH, UNCHANGED, DRIFT, UNKNOWN }

internal fun eligibleBaseline(scan: Snapshot?, now: Long): Boolean =
    scan != null && scan.time in (now - 120_000L)..now &&
        scan.values.isNotEmpty() && scan.values.size <= 32 &&
        scan.values.all { (id, state) -> moduleId.matches(id) && (state == PRESENT || state == DISABLED) }

// Store the selected row and direction in a reserved prefix outside the module ID alphabet.
internal object PlanStore {
    @Synchronized
    fun read(file: File): ModulePlan? {
        val saved = History.read(file).firstOrNull() ?: return null
        val key = saved.values.keys.singleOrNull { it.startsWith("@") || it.startsWith("+") }
            ?: throw IllegalArgumentException("Invalid plan")
        val id = key.drop(1)
        require(id !in saved.values)
        val values = saved.values.mapKeys { if (it.key == key) id else it.key }
        return ModulePlan(Snapshot(saved.time, values), id, key.startsWith("+"))
    }

    // A stale dialog must never clear a valid replacement or treat a transient I/O failure as corruption.
    @Synchronized
    fun resetDamaged(file: File): Boolean {
        try {
            read(file)
            return false
        } catch (_: IllegalArgumentException) {
            // Invalid structure.
        } catch (_: java.io.EOFException) {
            // Truncated record.
        } catch (_: java.io.UTFDataFormatException) {
            // Invalid encoded field.
        }
        History.clear(file)
        return true
    }

    @Synchronized
    fun replace(file: File, expected: ModulePlan?, next: ModulePlan?) {
        require(read(file) == expected)
        if (next == null) {
            History.clear(file)
            return
        }
        require(if (expected == null) !next.restoring else !expected.restoring && next == expected.copy(restoring = true))
        val prefix = if (next.restoring) "+" else "@"
        val values = next.before.values.mapKeys { if (it.key == next.id) prefix + it.key else it.key }
        History.save(file, Snapshot(next.before.time, values))
    }
}

internal data class Verification(val result: MarkerResult, val differences: List<String>)

internal fun ModulePlan.verify(current: Snapshot?): Verification {
    val result = check(current)
    if (current == null || current.time <= before.time) return Verification(result, emptyList())
    val expected = before.copy(values = before.values + (id to target))
    return Verification(result, compareScans(expected, current, modules = true))
}

internal fun checkpointDraft(base: Snapshot, scan: Snapshot?, id: String, now: Long): ModulePlan? {
    if (scan == null || scan.time <= base.time || !eligibleBaseline(scan, now)) return null
    if (id !in reviewCandidates(base, scan)) return null
    return ModulePlan(scan, id)
}
