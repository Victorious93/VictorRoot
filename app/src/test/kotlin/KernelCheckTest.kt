package com.victorious.victorroot

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class KernelCheckTest {
    @Test fun releaseMatrix() {
        assertNull(kernelCheck("4.19.300-avicii").target)
        assertNull(kernelCheck("5.4.1-android12").target)
        assertNull(kernelCheck("5.10.100-custom").target)
        assertNull(kernelCheck("6.1.10-android16").target)
        assertNull(kernelCheck("6.1.10-android14-android15").target)
        assertEquals("android14-6.1", kernelCheck("6.1.10-android14-11-gabc").target)
        assertEquals("android17-6.18-kg5", kernelCheck("6.18.32-android17-5-gabc").target)
        assertEquals("android17-6.18-kg6", kernelCheck("6.18.32-android17-7-gabc").target)
        assertNull(kernelCheck("6.18.32-android17").target)
    }

    private fun fixture(name: String = "kernelsu"): ByteArray {
        val b = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0, 0x464c457f)
        b.putShort(4, 258)
        b.put(6, 1)
        b.putShort(16, 1)
        b.putShort(18, 183)
        b.putInt(20, 1)
        b.putLong(40, 64)
        b.putShort(52, 64)
        b.putShort(58, 64)
        b.putShort(60, 3)
        b.putShort(62, 1)
        fun section(header: Int, type: Int, pos: Int, value: String) {
            b.putInt(header + 4, type)
            b.putLong(header + 24, pos.toLong())
            b.putLong(header + 32, value.length.toLong())
            b.position(pos)
            b.put(value.toByteArray())
        }
        section(128, 3, 256, "\u0000.modinfo\u0000")
        b.putInt(192, 1)
        section(192, 1, 288, "name=$name\u0000vermagic=6.1.11-android14-3 SMP\u0000")
        return b.array()
    }

    @Test fun moduleDigestCoversBytesOutsideTheVersionField() {
        val original = fixture()
        val result = inspectModuleFile(original.inputStream())
        val expected = java.security.MessageDigest.getInstance("SHA-256").digest(original)
            .joinToString("") { "%02x".format(it) }
        assertEquals(ReferenceCheck.MATCH, checkReference(expected.uppercase(), result.digest))
        original[9] = 1
        val changed = inspectModuleFile(original.inputStream())
        assertEquals(result.release, changed.release)
        assertEquals(ReferenceCheck.MISMATCH, checkReference(expected, changed.digest))
    }

    @Test fun metadataComparison() {
        val release = moduleRelease(fixture().inputStream())
        assertEquals("6.1.11-android14-3", release)
        assertTrue(compareModule(kernelCheck("6.1.30-android14-4"), release).contains("Same build"))
        assertTrue(compareModule(kernelCheck("5.10.22-android12"), release).contains("Different"))
        assertTrue(compareModule(kernelCheck("unknown"), release).contains("Cannot confirm"))
    }

    @Test fun rejectsMalformedOrUnrelatedFiles() {
        listOf(fixture("other"), fixture().copyOf(42), fixture().copyOf(300),
            fixture().also { it[18] = 62 }, fixture().also { it[47] = 127 },
            fixture().also { it[192] = -1 }, fixture().also { it[223] = -1 },
            fixture("kernelsu\u0000name=kernelsu")).forEach { data ->
            assertThrows(IllegalArgumentException::class.java) { moduleRelease(data.inputStream()) }
        }
    }
}
