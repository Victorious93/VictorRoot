package com.victorious.victorroot

import java.io.IOException
import java.util.concurrent.TimeUnit

enum class CheckResult(val title: String) {
    GRANTED("Last check returned UID 0"),
    DENIED("Root access denied"),
    UNAVAILABLE("su unavailable to this app"),
    TIMEOUT("No response within 20 seconds"),
    ERROR("Could not verify access")
}

internal fun interpret(exit: Int, output: String): CheckResult {
    val response = output.trim()
    return when {
        exit == 0 && response == "0" -> CheckResult.GRANTED
        exit == 0 && response.matches(Regex("[1-9][0-9]*")) -> CheckResult.DENIED
        exit != 0 && listOf("permission denied", "access denied", "not allowed", "request rejected")
            .any { response.contains(it, ignoreCase = true) } -> CheckResult.DENIED
        else -> CheckResult.ERROR
    }
}

// Run on an interruptible IO worker. Never accept a command from the UI or an intent.
internal fun checkRoot(start: () -> Process = {
    ProcessBuilder("su", "-c", "/system/bin/id -u").redirectErrorStream(true).start()
}): CheckResult {
    val child = try {
        start()
    } catch (e: IOException) {
        return if (e.message?.contains("error=2,") == true ||
            e.message?.contains("No such file", true) == true) CheckResult.UNAVAILABLE else CheckResult.ERROR
    } catch (_: SecurityException) {
        return CheckResult.DENIED
    }
    return try {
        child.outputStream.close()
        if (!child.waitFor(20, TimeUnit.SECONDS)) return CheckResult.TIMEOUT
        // Never wait for EOF from a descendant holding the pipe open.
        val input = child.inputStream
        val count = input.available()
        if (count !in 1..512) return CheckResult.ERROR
        val bytes = ByteArray(count)
        if (input.read(bytes) != count) return CheckResult.ERROR
        interpret(child.exitValue(), bytes.decodeToString())
    } catch (_: IOException) {
        CheckResult.ERROR
    } finally {
        if (child.isAlive) child.destroyForcibly()
        for (stream in listOf(child.inputStream, child.errorStream, child.outputStream)) {
            try { stream.close() } catch (_: IOException) { /* best effort */ }
        }
    }
}
