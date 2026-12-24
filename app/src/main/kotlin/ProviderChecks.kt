package com.victorious.victorroot

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InterruptedIOException

internal enum class ConfigResult(val message: String) {
    FULL("Both symbol options are enabled. This alone cannot establish APatch compatibility."),
    LIMITED("KALLSYMS is enabled without KALLSYMS_ALL. Upstream describes initial support only."),
    MISSING("KALLSYMS is disabled. This configuration lacks a required option."),
    UNKNOWN("Missing or ambiguous settings. Choose the complete plain-text kernel configuration.")
}

internal fun inspectConfig(input: InputStream): ConfigResult {
    val bytes = ByteArrayOutputStream()
    val block = ByteArray(8192)
    while (true) {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        val n = input.read(block)
        if (n == -1) break
        require(n > 0 && bytes.size() + n <= 2 * 1024 * 1024)
        bytes.write(block, 0, n)
    }
    val text = bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
    require('\u0000' !in text)
    val flags = mutableMapOf<String, Boolean>()
    val names = listOf("CONFIG_KALLSYMS", "CONFIG_KALLSYMS_ALL")
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        for (name in names) {
            val enabled = when (line) {
                "$name=y" -> true
                "$name=n", "# $name is not set" -> false
                else -> {
                    if (line.startsWith("$name=") || line.startsWith("$name ") ||
                        line == name || line.startsWith("# $name ")) return ConfigResult.UNKNOWN
                    continue
                }
            }
            if (flags.put(name, enabled) != null) return ConfigResult.UNKNOWN
        }
    }
    return when {
        flags[names[0]] == false -> ConfigResult.MISSING
        flags.size < 2 -> ConfigResult.UNKNOWN
        flags[names[1]] == true -> ConfigResult.FULL
        else -> ConfigResult.LIMITED
    }
}

internal fun providerManagers(method: RootMethod): Set<String> = when (method) {
    RootMethod.MAGISK -> setOf("com.topjohnwu.magisk")
    RootMethod.KERNELSU -> setOf("me.weishu.kernelsu", "com.rifsxd.ksunext", "com.sukisu.nova")
    RootMethod.APATCH -> setOf("me.bmax.apatch", "me.yuki.folk")
}
