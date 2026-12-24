package com.victorious.victorroot

import java.io.ByteArrayInputStream
import java.io.IOException
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class CheckpointFileTest {
    private val sample = Snapshot(1766540000000L, linkedMapOf(
        "zygisk_lsposed" to PRESENT, "busybox-ndk" to DISABLED, "old.module" to "Removal pending"))

    @Test fun roundTripsSortedEntries() {
        val bytes = encodeCheckpoint(sample)
        assertEquals("VictorRoot module checkpoint 1\ntime\t1766540000000\nbusybox-ndk\tDisable marker\n" +
            "old.module\tRemoval pending\nzygisk_lsposed\tPresent\n", bytes.decodeToString())
        assertEquals(sample, decodeCheckpoint(bytes))
        val empty = Snapshot(5L, emptyMap())
        assertEquals(empty, decodeCheckpoint(encodeCheckpoint(empty)))
    }

    @Test fun rejectsEditedOrForeignFiles() {
        val good = encodeCheckpoint(sample).decodeToString()
        val bad = listOf(
            "", good.removeSuffix("\n"), good.replace("checkpoint 1", "checkpoint 2"),
            good.replace("time\t1766540000000", "time\t0"), good.replace("time\t1766540000000", "time\t-5"),
            good.replace("time\t", "time="), good.replace("Present", "Enabled"),
            good.replace("busybox-ndk", "../x"), good.replace("busybox-ndk", "."),
            good + "busybox-ndk\tPresent\n", good + "extra\tPresent\tmore\n", good.replace("\n", "\r\n"),
            "VictorRoot module checkpoint 1\ntime\t1\n" + (0..32).joinToString("") { "m$it\tPresent\n" })
        for (text in bad) assertThrows(IllegalArgumentException::class.java, { decodeCheckpoint(text.toByteArray()) }, text)
        assertThrows(Exception::class.java) { decodeCheckpoint(byteArrayOf(0xC3.toByte(), 0x28)) }
    }

    @Test fun refusesToWriteUnexpectedEntries() {
        assertThrows(IllegalArgumentException::class.java) { encodeCheckpoint(Snapshot(1L, mapOf("a b" to PRESENT))) }
        assertThrows(IllegalArgumentException::class.java) { encodeCheckpoint(Snapshot(1L, mapOf("a" to "Unavailable"))) }
        assertThrows(IllegalArgumentException::class.java) { encodeCheckpoint(Snapshot(0L, emptyMap())) }
    }

    @Test fun boundsReads() {
        assertEquals(10, readBounded(ByteArrayInputStream(ByteArray(10))).size)
        assertEquals(CHECKPOINT_FILE_LIMIT, readBounded(ByteArrayInputStream(ByteArray(CHECKPOINT_FILE_LIMIT))).size)
        assertThrows(IOException::class.java) { readBounded(ByteArrayInputStream(ByteArray(CHECKPOINT_FILE_LIMIT + 1))) }
    }
}
