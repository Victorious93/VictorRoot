package com.victorious.victorroot

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class InstallImageTest {
    private fun image(v: Int, kernel: Int = 4096, ramdisk: Int = 4096): ByteArray {
        val bytes = ByteArray(4096 + kernel + ramdisk)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("ANDROID!".toByteArray())
        buf.putInt(40, v)
        buf.putInt(8, kernel)
        if (v >= 3) {
            buf.putInt(12, ramdisk)
            buf.putInt(20, if (v == 4) 1584 else 1580)
        } else {
            buf.putInt(16, ramdisk)
            buf.putInt(36, 4096)
            if (v > 0) buf.putInt(1644, if (v == 1) 1648 else 1660)
        }
        return bytes
    }

    @Test fun readsHeaderVersionsAndRejectsWrongLayouts() {
        for (version in 0..4) {
            val bytes = image(version)
            val result = StockStore.inspect(bytes.inputStream())
            assertEquals(version, result.version)
            assertThrows(IllegalArgumentException::class.java) { StockStore.inspect(bytes.dropLast(1).toByteArray().inputStream()) }
        }
        assertTrue(StockStore.inspect(image(4, kernel = 0).inputStream()).assessment(RootMethod.APATCH).startsWith("Blocked"))
        val boot = StockStore.inspect(image(4, ramdisk = 0).inputStream())
        assertTrue(boot.assessment(RootMethod.KERNELSU).startsWith("Blocked"))
        assertTrue(boot.assessment(RootMethod.MAGISK).startsWith("Blocked"))
        for (bytes in listOf(ByteArray(4096), image(5), image(3, kernel = 0), image(4, 0, 0))) {
            assertThrows(IllegalArgumentException::class.java) { StockStore.inspect(bytes.inputStream()) }
        }
    }

    @Test fun copyIsVerifiedAndNeverReplacesDamagedData(@TempDir dir: File) {
        val bytes = image(2)
        val record = StockStore.stage(dir, bytes.inputStream())
        assertEquals(record, StockStore.stage(dir, bytes.inputStream()))
        val file = storedImage(dir, record.digest)
        assertArrayEquals(bytes, file.readBytes())
        file.writeText("damaged")
        assertThrows(IllegalArgumentException::class.java) { StockStore.stage(dir, bytes.inputStream()) }
        assertEquals("damaged", file.readText())
        assertThrows(IllegalArgumentException::class.java) { StockStore.stage(dir, ByteArray(10).inputStream()) }
        assertEquals(1, dir.listFiles()!!.size)
        assertThrows(IllegalArgumentException::class.java) { storedImage(dir, "../any") }
    }

    @Test fun deviceHintsAreSpecific() {
        assertTrue(nordTarget("AC2003", "unknown"))
        assertTrue(nordTarget("unknown", "avicii"))
        assertFalse(nordTarget("Nord 2 5G", "denniz"))
    }
    @Test fun comparesPayloadsInsteadOfTrustingFileChanges() {
        fun read(bytes: ByteArray) = StockStore.inspect(bytes.inputStream())
        val original = read(image(4))
        val kernel = read(image(4).also { it[4096] = 9 })
        val ramdisk = read(image(4).also { it[8192] = 7 })
        val both = read(image(4).also { it[4096] = 9; it[8192] = 7 })
        for (method in RootMethod.entries) {
            val ap = method == RootMethod.APATCH
            assertEquals(Difference.SAME, compareImages(original, original, method))
            assertEquals(Difference.LAYOUT, compareImages(original, read(image(3)), method))
            assertEquals(Difference.OTHER, compareImages(original, both, method))
            assertEquals(Difference.TARGET, compareImages(original, if (ap) kernel else ramdisk, method))
            assertEquals(Difference.OTHER, compareImages(original, if (ap) ramdisk else kernel, method))
            assertEquals(Difference.UNCHANGED, compareImages(original, read(image(4) + 1.toByte()), method))
        }
        val init = image(4, kernel = 0)
        assertEquals(Difference.NO_TARGET, compareImages(read(init), read(init + 1.toByte()), RootMethod.APATCH))
    }

    @Test fun hashesUnalignedLegacyPayloadsAcrossShortReads() {
        val bytes = image(0)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(36, 2048)
        buf.putInt(8, 2049)
        fun read() = StockStore.inspect(object : java.io.ByteArrayInputStream(bytes) {
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(17, len))
        })
        val first = read()
        bytes[2048] = 5
        val second = read()
        assertNotEquals(first.kernelHash, second.kernelHash)
        bytes[4097] = 4
        assertEquals(second.kernelHash, read().kernelHash)
        bytes[6144] = 6
        assertNotEquals(first.ramdiskHash, read().ramdiskHash)
    }

    @Test fun exportChecksSourceAndDestination(@TempDir dir: File) {
        val bytes = image(4)
        val stock = StockStore.stage(dir, bytes.inputStream())
        val out = java.io.ByteArrayOutputStream()
        StockStore.export(dir, stock.digest, { out }, { out.toByteArray().inputStream() })
        assertArrayEquals(bytes, out.toByteArray())
        assertThrows(IllegalArgumentException::class.java) {
            StockStore.export(dir, stock.digest, { java.io.ByteArrayOutputStream() }, { image(3).inputStream() })
        }
        storedImage(dir, stock.digest).writeBytes(image(3))
        assertThrows(IllegalArgumentException::class.java) {
            StockStore.export(dir, stock.digest, { error("must not open") }, { error("must not read") })
        }
    }
}
