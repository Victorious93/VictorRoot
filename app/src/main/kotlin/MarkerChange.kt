package com.victorious.victorroot

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

// Revalidate on generation. The only interpolated names are strict ModulePlan IDs.
internal fun markerScript(plan: ModulePlan): String {
    val p = ModulePlan(plan.before.copy(values = plan.before.values.toMap()), plan.id, plan.restoring)
    return buildString {
        appendLine("set -eu")
        appendLine("unset CDPATH")
        appendLine("PATH=/system/bin")
        appendLine("[ \"\$(id -u)\" = 0 ] || exit 1")
        appendLine("[ ! -L /data/adb ] && [ ! -L /data/adb/modules ] || exit 1")
        appendLine("cd /data/adb/modules || exit 1")
        appendLine("set -- ./*")
        appendLine("[ \"\$#\" -eq ${p.before.values.size} ] || exit 1")
        for ((id, original) in p.before.values) {
            val disabled = if (id == p.id) p.target == PRESENT else original == DISABLED
            appendLine("[ -d './$id' ] && [ ! -L './$id' ] || exit 1")
            for (name in listOf("remove", "update", "disable")) {
                val file = "./$id/$name"
                appendLine("[ ! -L '$file' ] || exit 1")
                if (name == "disable" && disabled) {
                    appendLine("[ -f '$file' ] && [ ! -s '$file' ] || exit 1")
                } else appendLine("[ ! -e '$file' ] || exit 1")
            }
        }
        appendLine("cd './${p.id}' || exit 1")
        appendLine("[ ! -L disable ] || exit 1")
        if (p.target == DISABLED) {
            appendLine("set -C")
            appendLine("umask 022")
            appendLine(": > disable")
        } else {
            appendLine("[ -f disable ] && [ ! -s disable ] || exit 1")
            appendLine("rm ./disable")
        }
    }
}

internal object MarkerChange {
    @Synchronized
    fun apply(file: File, plan: ModulePlan): Boolean {
        return try {
            if (PlanStore.read(file) != plan) return false
            val child = ProcessBuilder("su", "-c", markerScript(plan))
                .redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
            try {
                child.outputStream.close()
                child.waitFor(20, TimeUnit.SECONDS) && child.exitValue() == 0
            } finally {
                if (child.isAlive) child.destroyForcibly()
            }
        } catch (_: IOException) { false }
          catch (_: SecurityException) { false }
          catch (_: IllegalArgumentException) { false }
    }
}
