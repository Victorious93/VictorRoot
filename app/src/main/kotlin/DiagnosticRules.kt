// Victorious <Victorious93@users.noreply.github.com>
package com.victorious.victorroot

import java.io.InputStream

internal data class DiagnosticRules(
    val blocks: Set<LocalAction>,
    val single: Set<LocalAction>,
    val packages: Map<LocalAction, String>
) {
    fun encode() = "VictorSU-1\n" + LocalAction.entries.joinToString("\n") {
        "${it.name}|${it in blocks}|${it in single}|${packages[it].orEmpty()}"
    }

    fun exportVerified(write: () -> java.io.OutputStream, reopen: () -> InputStream) {
        val expected = encode().toByteArray()
        require(expected.size <= MAX_BYTES)
        write().use { it.write(expected) }
        reopen().buffered().use { input ->
            for (byte in expected) require(input.read() == (byte.toInt() and 255))
            require(input.read() == -1)
        }
    }

    fun merge(other: DiagnosticRules): DiagnosticRules {
        require(packages.all { (action, pkg) -> other.packages[action]?.let { it == pkg } ?: true })
        return DiagnosticRules(blocks + other.blocks, single + other.single, packages + other.packages)
    }

    companion object {
        private const val MAX_BYTES = 2048

        fun read(input: InputStream, known: Set<String>): DiagnosticRules {
            val bytes = ByteArray(MAX_BYTES + 1)
            var size = 0
            while (size < bytes.size) {
                val count = input.read(bytes, size, bytes.size - size)
                if (count < 0) break
                require(count > 0)
                size += count
            }
            require(size < bytes.size)
            val lines = String(bytes, 0, size, Charsets.UTF_8).lines()
            require(lines.size == LocalAction.entries.size + 1 && lines.first() == "VictorSU-1")
            val blocked = mutableSetOf<LocalAction>()
            val once = mutableSetOf<LocalAction>()
            val apps = mutableMapOf<LocalAction, String>()
            LocalAction.entries.forEachIndexed { index, action ->
                val row = lines[index + 1].split('|')
                require(row.size == 4 && row[0] == action.name)
                if (row[1].toBooleanStrict()) blocked.add(action)
                if (row[2].toBooleanStrict()) once.add(action)
                if (row[3].isNotEmpty()) {
                    require(row[3] in known)
                    apps[action] = row[3]
                }
            }
            return DiagnosticRules(blocked, once, apps)
        }
    }
}
