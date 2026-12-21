package com.victorious.victorroot

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

internal data class Snapshot(val time: Long, val values: Map<String, String>)

internal fun moduleSnapshot(time: Long, modules: ModuleList): Snapshot? {
    if (modules.incomplete) return null
    val values = modules.rows.associate { it.substringBefore(" · ") to it.substringAfter(" · ") }
    return if (values.size == modules.rows.size) Snapshot(time, values) else null
}

internal fun compareScans(before: Snapshot, now: Snapshot, modules: Boolean): List<String> {
    fun missing(value: String?) = value == null || value == "Unavailable" ||
        value == "Access blocked" || value.startsWith("Requires Android")
    return (before.values.keys + now.values.keys).sorted().mapNotNull { key ->
        val old = before.values[key]
        val new = now.values[key]
        when {
            modules && old == null -> "$key · Newly listed ($new)"
            modules && new == null -> "$key · No longer listed"
            missing(old) || missing(new) -> "$key · Cannot compare"
            old != new -> "$key · $old → $new"
            else -> null
        }
    }
}

internal object History {
    private const val LIMIT = 5

    @Synchronized
    fun read(file: File): List<Snapshot> {
        if (!file.exists()) return emptyList()
        require(file.length() in 1L..131072L)
        return DataInputStream(file.inputStream().buffered()).use { input ->
            require(input.readInt() == 1)
            val size = input.readInt()
            require(size in 1..LIMIT)
            val result = List(size) {
                val time = input.readLong()
                val count = input.readInt()
                require(count in 0..32)
                val values = linkedMapOf<String, String>()
                repeat(count) {
                    val key = input.readUTF()
                    val value = input.readUTF()
                    require(key.length in 1..128 && value.length in 1..128)
                    require(values.put(key, value) == null)
                }
                Snapshot(time, values)
            }
            require(input.read() == -1)
            result
        }
    }

    @Synchronized
    fun save(file: File, sample: Snapshot): List<Snapshot> {
        val previous = read(file)
        if (previous.firstOrNull() == sample) return previous
        val next = listOf(sample) + previous.take(LIMIT - 1)
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            DataOutputStream(temp.outputStream().buffered()).use { output ->
                output.writeInt(1)
                output.writeInt(next.size)
                for (item in next) {
                    output.writeLong(item.time)
                    require(item.values.size <= 32)
                    output.writeInt(item.values.size)
                    item.values.forEach { (key, value) ->
                        require(key.length in 1..128 && value.length in 1..128)
                        output.writeUTF(key)
                        output.writeUTF(value)
                    }
                }
            }
            Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE)
        } finally {
            temp.delete()
        }
        return next
    }

    @Synchronized
    fun clear(file: File): List<Snapshot> {
        Files.deleteIfExists(File(file.parentFile, file.name + ".tmp").toPath())
        Files.deleteIfExists(file.toPath())
        return emptyList()
    }
}
