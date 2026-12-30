package com.victorious.victorroot

import java.io.IOException
import java.util.concurrent.TimeUnit

/** One app the firewall can block: a third-party package and the Linux UID Android gave it. */
internal data class FirewallApp(val packageName: String, val uid: Int)

/** What the firewall chain holds right now, read with root. */
internal data class FirewallState(val hooked: Boolean, val blockedUids: Set<Int>)

/**
 * Per-app internet blocking with root, in the style of iptables firewalls: one chain of our own, `victorroot_fw`,
 * hooked at the top of OUTPUT for IPv4 and IPv6, with one DROP rule per blocked app UID. Rules live in the kernel only,
 * so a restart clears them; [CLEAR] removes them at once. Every script here is built from fixed text plus numeric
 * UIDs checked by [isAppUid]; nothing typed or received from another app is ever put into a command.
 */
internal object Firewall {
    const val CHAIN = "victorroot_fw"
    private const val CAP = 256 * 1024
    private val LINE = Regex("""^package:([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+) uid:(\d{1,9})$""")
    private val RULE = Regex("""^-A $CHAIN -m owner --uid-owner (\d{1,9}) -j DROP$""")

    /** Lists third-party apps and their UIDs through the package service, so VictorRoot needs no see-all-apps permission. */
    const val LIST = "PATH=/system/bin; cmd package list packages -3 -U"

    /** An app UID: Android gives apps 10000 to 19999 inside each user (user × 100000 + app ID). */
    fun isAppUid(uid: Int): Boolean = uid >= 10_000 && uid % 100_000 in 10_000..19_999

    fun parseApps(output: String): List<FirewallApp> = output.lineSequence().mapNotNull { line ->
        LINE.matchEntire(line.trim())?.let { m ->
            m.groupValues[2].toIntOrNull()?.takeIf(::isAppUid)?.let { FirewallApp(m.groupValues[1], it) }
        }
    }.distinctBy { it.packageName }.sortedBy { it.packageName }.toList()

    private const val HEADER = "set -u\nPATH=/system/bin\n[ \"\$(id -u)\" = 0 ] || exit 1\n"

    /** Replaces the chain's rules with one DROP per UID. Fails as a whole if either table refuses a step. */
    fun applyScript(uids: Collection<Int>): String {
        val safe = uids.filter(::isAppUid).toSortedSet()
        require(safe.size == uids.toSet().size) { "Only app UIDs can be blocked" }
        return buildString {
            append(HEADER)
            for (table in listOf("iptables", "ip6tables")) {
                appendLine("$table -w -N $CHAIN 2>/dev/null")
                appendLine("$table -w -F $CHAIN || exit 1")
                appendLine("$table -w -C OUTPUT -j $CHAIN 2>/dev/null || $table -w -I OUTPUT 1 -j $CHAIN || exit 1")
                for (uid in safe) appendLine("$table -w -A $CHAIN -m owner --uid-owner $uid -j DROP || exit 1")
            }
        }
    }

    /** Removes the hook and the chain from both tables. Safe to run when nothing is there. */
    val CLEAR: String = buildString {
        append(HEADER)
        for (table in listOf("iptables", "ip6tables")) {
            // Bounded: a hook added more than once is removed, and a table that keeps answering yes cannot loop forever.
            appendLine("for i in 1 2 3 4 5; do $table -w -D OUTPUT -j $CHAIN 2>/dev/null || break; done")
            appendLine("$table -w -F $CHAIN 2>/dev/null")
            appendLine("$table -w -X $CHAIN 2>/dev/null")
        }
        appendLine("exit 0")
    }

    /** Prints HOOKED or UNHOOKED, then the IPv4 chain's rules. */
    val READ: String = HEADER +
        "if iptables -w -C OUTPUT -j $CHAIN 2>/dev/null; then echo HOOKED; else echo UNHOOKED; fi\n" +
        "iptables -w -S $CHAIN 2>/dev/null\nexit 0\n"

    fun parseState(output: String): FirewallState? {
        val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val hooked = when (lines.firstOrNull()) {
            "HOOKED" -> true
            "UNHOOKED" -> false
            else -> return null
        }
        val uids = lines.drop(1).mapNotNull { RULE.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }.filter(::isAppUid).toSet()
        return FirewallState(hooked, uids)
    }

    /** Runs one script with `su -c`, waits up to 20 seconds and returns its exit code and output, or null on failure. */
    fun run(script: String, start: (String) -> Process = { ProcessBuilder("su", "-c", it).redirectErrorStream(true).start() }): Pair<Int, String>? {
        val child = try {
            start(script)
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
        return try {
            child.outputStream.close()
            if (!child.waitFor(20, TimeUnit.SECONDS)) return null
            // Read only what the finished process left; never wait for EOF from a descendant holding the pipe.
            val input = child.inputStream
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (input.available() > 0 && out.size() <= CAP) {
                val n = input.read(buffer, 0, minOf(buffer.size, input.available()))
                if (n <= 0) break
                out.write(buffer, 0, n)
            }
            if (out.size() > CAP) null else child.exitValue() to out.toString(Charsets.UTF_8.name())
        } catch (_: IOException) {
            null
        } finally {
            if (child.isAlive) child.destroyForcibly()
        }
    }
}
