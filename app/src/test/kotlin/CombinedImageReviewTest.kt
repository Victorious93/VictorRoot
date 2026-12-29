package com.victorious.victorroot

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class CombinedImageReviewTest {
    @Test fun repeatableAndIsolated(@TempDir dir: File) {
        val existing = File(dir, "keep.img").apply { writeText("untouched") }
        repeat(2) {
            recoverySelfTest(dir)
            assertEquals(listOf(existing), dir.listFiles()!!.toList())
            assertEquals("untouched", existing.readText())
        }
    }

    private fun gzip(input: ByteArray) = ByteArrayOutputStream().also { output ->
        GZIPOutputStream(output).use { it.write(input) }
    }.toByteArray()

    @Test fun restoredImageReproducesKernelFactsWithoutInheritingSourceClaims(@TempDir dir: File) {
        val release = "6.1.25-android14-3"
        val config = gzip("CONFIG_KALLSYMS=y\nCONFIG_KALLSYMS_ALL=y\n".toByteArray())
        val kernel = gzip("Linux version $release (test)\nIKCFG_ST".toByteArray() +
            config + "IKCFG_ED".toByteArray())
        val bytes = ByteArray(12288)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("ANDROID!".toByteArray())
            putInt(8, kernel.size)
            putInt(12, 4096)
            putInt(20, 1584)
            putInt(40, 4)
        }
        kernel.copyInto(bytes, 4096)
        val stock = StockStore.stage(dir, bytes.inputStream())
        val report = requireNotNull(inspectKernel(dir, stock))
        assertEquals(release, report.release)
        assertEquals(ConfigResult.FULL, report.config)

        val zip = ByteArrayOutputStream()
        val exported = ImageBackup.export(dir, stock.digest, { zip }, { zip.toByteArray().inputStream() })
        assertTrue(ImageBackup.matches(zip.toByteArray().inputStream(), stock))
        val original = ImageEvidence(stock.digest, BuildCheck.MATCH, stock.digest, backup = "matched")
        assertEquals(original, original.afterTask(exported.digest, false, null))

        val other = File(dir, "restored")
        val restored = ImageBackup.restore(other, zip.toByteArray().inputStream())
        assertEquals(stock, restored)
        assertEquals(report, inspectKernel(other, restored))
        assertEquals(ImageEvidence(stock.digest), original.afterTask(restored.digest, true, null))
    }
}
