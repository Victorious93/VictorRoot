package com.victorious.victorroot

import java.io.*
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorOutputStream
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ImageKernelTest {
    private val phone = "6.1.25-android14-3"
    private val raw = "Linux version $phone (builder)".toByteArray()
    private fun hash(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)
        .joinToString("") { "%02x".format(it) }
    private fun gzip(data: ByteArray) = ByteArrayOutputStream().also { bytes ->
        GZIPOutputStream(bytes).use { it.write(data) }
    }.toByteArray()
    private fun read(data: ByteArray) = kernelBanner(data.inputStream(), data.size.toLong(), hash(data))

    @Test fun findsBoundaryAndCompressedBanners() {
        assertEquals(phone, read(ByteArray(32765) + raw))
        assertEquals(phone, read(gzip(raw)))
        assertEquals(phone, read(raw + raw))
        assertNull(read(raw + "Linux version 5.10.1-android12 other".toByteArray()))
        assertNull(read(ByteArray(500)))
    }

    @Test fun cannotReadRamdiskOrTrustChangedKernel() {
        val kernel = ByteArray(4096)
        val input = (kernel + raw).inputStream()
        assertNull(kernelBanner(input, kernel.size.toLong(), hash(kernel)))
        assertEquals(raw.size, input.available())
        assertThrows(IOException::class.java) { kernelBanner(raw.inputStream(), raw.size.toLong(), hash(kernel)) }
        assertThrows(EOFException::class.java) { kernelBanner(raw.inputStream(), 4096, hash(kernel)) }
    }

    @Test fun limitsExpandedDataAndRejectsCorruption() {
        val compressed = gzip(raw + ByteArray(10000))
        assertNull(kernelBanner(compressed.inputStream(), compressed.size.toLong(), hash(compressed), 512))
        assertThrows(IOException::class.java) { read(compressed.copyOf(compressed.size - 4)) }
    }

    private fun embedded(text: String) =
        "IKCFG_ST".toByteArray() + gzip(text.toByteArray()) + "IKCFG_ED".toByteArray()
    private fun scan(bytes: ByteArray) = scanKernel(bytes.inputStream(), bytes.size.toLong(), hash(bytes))
    private val settings = "CONFIG_KALLSYMS=y\nCONFIG_KALLSYMS_ALL=y\n"

    @Test fun findsEmbeddedSettingsAcrossBoundariesAndCodecs() {
        val member = embedded(settings)
        val bytes = ByteArray(32765) + member + raw
        val xz = ByteArrayOutputStream().also { output ->
            XZOutputStream(output, LZMA2Options(1)).use { it.write(bytes) }
        }.toByteArray()
        val lz4 = ByteArrayOutputStream().also { output ->
            FramedLZ4CompressorOutputStream(output).use { it.write(bytes) }
        }.toByteArray()
        for (data in listOf(bytes, gzip(bytes), xz, lz4)) {
            val result = requireNotNull(scan(data))
            assertEquals(phone, result.release)
            assertEquals(ConfigResult.FULL, result.config)
        }
        assertEquals(ConfigResult.FULL, scan(ByteArray(32771 - member.size) + member)?.config)
        assertThrows(IOException::class.java) {
            scanKernel(xz.inputStream(), xz.size.toLong(), hash(bytes))
        }
    }

    @Test fun missingCorruptOrAmbiguousConfigCannotPass() {
        val member = embedded(settings)
        assertNull(scan(raw)?.config)
        assertEquals(ConfigResult.UNKNOWN, scan(member + member)?.config)
        assertEquals(ConfigResult.UNKNOWN, scan(member.copyOf(member.size - 1))?.config)
        assertEquals(ConfigResult.UNKNOWN, scan("IKCFG_STbadIKCFG_ED".toByteArray())?.config)
        assertEquals(ConfigResult.UNKNOWN, scan(embedded(settings + "#".repeat(2097152)))?.config)
        assertEquals(ConfigResult.MISSING, scan(embedded("# CONFIG_KALLSYMS is not set"))?.config)
        assertNull(scan(byteArrayOf(2, 33, 76, 24) + raw))
        val joined = raw + member
        assertNull(scanKernel(joined.inputStream(), raw.size.toLong(), hash(raw))?.config)
    }

    @Test fun checksThreeInputsIndependently() {
        assertTrue(kernelSummary(phone, phone, phone).contains("All three"))
        assertTrue(kernelSummary(phone, phone, "6.1.26-android14-3").contains("releases differ"))
        assertTrue(kernelSummary(phone, phone, null).contains("Inspect a module"))
        assertTrue(kernelSummary(phone, phone, "4.19.1").contains("unresolved"))
        assertTrue(kernelSummary(phone, phone, "6.6.2-android15").contains("Conflicting"))
        assertTrue(kernelSummary(phone, "6.1.26-android14-3", phone).contains("releases differ"))
        assertTrue(kernelSummary("4.19.1", "4.19.1", "4.19.1").contains("Cannot confirm"))
    }
}
