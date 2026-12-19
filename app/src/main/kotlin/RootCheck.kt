package com.victorious.victorroot

import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * The only command VictorRoot ever runs through su. It is fixed here and never
 * built from user input, so the check can only ask "am I uid 0?".
 */
val ROOT_CHECK_COMMAND: List<String> = listOf("su", "-c", "id -u")

/** Longer than Magisk's default 10 second prompt, so a slow tap still counts. */
const val ROOT_CHECK_TIMEOUT_MS = 20_000L

/** `id -u` prints a few bytes; anything past this is ignored. */
internal const val MAX_OUTPUT_BYTES = 256

sealed interface RootCheck {
    /** su ran and reported uid 0. */
    data object Granted : RootCheck
    /** su ran but exited non-zero, which is how managers report a denial. */
    data object Denied : RootCheck
    /** No su binary the app can start. */
    data object Unavailable : RootCheck
    /** No answer within the timeout; the process was killed. */
    data object TimedOut : RootCheck
    /** Anything else, such as su exiting 0 without uid 0. */
    data class Failed(val reason: String) : RootCheck
}

/** A started check process; abstracted so the logic is unit-testable. */
interface CheckProcess {
    fun waitFor(timeoutMs: Long): Boolean
    fun exitValue(): Int
    fun output(): InputStream
    fun destroy()
}

fun interface Launcher {
    @Throws(IOException::class)
    fun start(command: List<String>): CheckProcess
}

/**
 * Runs [ROOT_CHECK_COMMAND] once and classifies the result. Blocking; call it
 * off the main thread. The process is always destroyed before returning.
 */
fun checkRoot(launcher: Launcher, timeoutMs: Long = ROOT_CHECK_TIMEOUT_MS): RootCheck {
    val process = try {
        launcher.start(ROOT_CHECK_COMMAND)
    } catch (_: IOException) {
        return RootCheck.Unavailable
    } catch (_: SecurityException) {
        return RootCheck.Failed("Android blocked starting su")
    }
    return try {
        if (!process.waitFor(timeoutMs)) {
            RootCheck.TimedOut
        } else {
            val lines = process.output().use { readCapped(it) }.lines().map { it.trim() }
            when {
                process.exitValue() != 0 -> RootCheck.Denied
                "0" in lines -> RootCheck.Granted
                else -> RootCheck.Failed("su answered without root (uid ${uidOf(lines)})")
            }
        }
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        RootCheck.Failed("Check was interrupted")
    } catch (_: IOException) {
        RootCheck.Failed("Could not read the result")
    } finally {
        process.destroy()
    }
}

internal fun readCapped(input: InputStream): String {
    val buffer = ByteArray(MAX_OUTPUT_BYTES)
    var total = 0
    while (total < buffer.size) {
        val n = input.read(buffer, total, buffer.size - total)
        if (n < 0) break
        total += n
    }
    return String(buffer, 0, total, Charsets.UTF_8)
}

private fun uidOf(lines: List<String>): String =
    lines.firstOrNull { line -> line.isNotEmpty() && line.all { it.isDigit() } }?.take(10) ?: "unknown"

/** The real launcher: stderr is merged into stdout and stdin is closed at once. */
val systemLauncher = Launcher { command ->
    val process = ProcessBuilder(command).redirectErrorStream(true).start()
    process.outputStream.close()
    object : CheckProcess {
        override fun waitFor(timeoutMs: Long) = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        override fun exitValue() = process.exitValue()
        override fun output(): InputStream = process.inputStream
        override fun destroy() { process.destroyForcibly() }
    }
}
