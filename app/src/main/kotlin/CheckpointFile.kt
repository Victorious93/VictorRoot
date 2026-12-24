package com.victorious.victorroot

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

// Plain-text copy of one recovery checkpoint, so it can be kept off the phone and
// brought back after a reinstall. Only folder names, marker states and the scan time.
private const val HEADER = "VictorRoot module checkpoint 1"
internal const val CHECKPOINT_FILE_LIMIT = 8192
private val checkpointStates = setOf(PRESENT, DISABLED, "Removal pending")
private val checkpointId = Regex("[A-Za-z0-9_.-]{1,64}")
private val checkpointTime = Regex("[1-9][0-9]{0,14}")

private fun checkEntry(id: String, state: String) {
    require(checkpointId.matches(id) && id != "." && id != ".." && state in checkpointStates)
}

internal fun encodeCheckpoint(snapshot: Snapshot): ByteArray {
    require(snapshot.time > 0 && snapshot.values.size <= 32)
    val lines = snapshot.values.entries.sortedBy { it.key }.map { (id, state) ->
        checkEntry(id, state)
        "$id\t$state"
    }
    return (listOf(HEADER, "time\t${snapshot.time}") + lines).joinToString("\n", postfix = "\n").encodeToByteArray()
}

internal fun decodeCheckpoint(bytes: ByteArray): Snapshot {
    require(bytes.size in 1..CHECKPOINT_FILE_LIMIT)
    val text = bytes.decodeToString(throwOnInvalidSequence = true)
    require(text.endsWith("\n"))
    val lines = text.removeSuffix("\n").split('\n')
    require(lines.size in 2..34 && lines[0] == HEADER)
    val time = lines[1].removePrefix("time\t")
    require(lines[1].startsWith("time\t") && checkpointTime.matches(time))
    val values = linkedMapOf<String, String>()
    for (line in lines.drop(2)) {
        val parts = line.split('\t')
        require(parts.size == 2)
        checkEntry(parts[0], parts[1])
        require(values.put(parts[0], parts[1]) == null)
    }
    return Snapshot(time.toLong(), values)
}

// Reads at most limit + 1 bytes so an oversized document is rejected without loading it.
internal fun readBounded(input: InputStream, limit: Int = CHECKPOINT_FILE_LIMIT): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(1024)
    while (true) {
        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
        val count = input.read(buf)
        if (count < 0) break
        out.write(buf, 0, count)
        if (out.size() > limit) throw IOException("Checkpoint file too large")
    }
    return out.toByteArray()
}
