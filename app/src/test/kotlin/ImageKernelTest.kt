package com.victorious.victorroot

import java.io.*
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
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

    @Test fun checksThreeInputsIndependently() {
        assertTrue(kernelSummary(phone, phone, phone).contains("All three"))
        assertTrue(kernelSummary(phone, phone, null).contains("Inspect a module"))
        assertTrue(kernelSummary(phone, phone, "4.19.1").contains("unresolved"))
        assertTrue(kernelSummary(phone, phone, "6.6.2-android15").contains("Conflicting"))
        assertTrue(kernelSummary(phone, "6.1.26-android14-3", phone).contains("releases differ"))
        assertTrue(kernelSummary("4.19.1", "4.19.1", "4.19.1").contains("Cannot confirm"))
    }
}
