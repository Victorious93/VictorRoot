package com.victorious.victorroot

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

// Never use the installer directory, a picked URI, a real kernel or a patch engine.
internal fun recoverySelfTest(cache: File) {
    val work = Files.createTempDirectory(cache.toPath(), "image-test-").toFile()
    try {
        val bytes = ByteArray(12288)
        val config = ByteArrayOutputStream()
        GZIPOutputStream(config).use {
            it.write("CONFIG_KALLSYMS=y\nCONFIG_KALLSYMS_ALL=y\n".toByteArray())
        }
        val release = "6.1.25-android14-3"
        val kernel = "Linux version $release (sample)\nIKCFG_ST".toByteArray() +
            config.toByteArray() + "IKCFG_ED".toByteArray()
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("ANDROID!".toByteArray())
            putInt(8, kernel.size)
            putInt(12, 4096)
            putInt(20, 1584)
            putInt(40, 4)
        }
        kernel.copyInto(bytes, 4096)
        val stock = StockStore.stage(work, bytes.inputStream())
        val report = checkNotNull(inspectKernel(work, stock))
        check(report.release == release && report.config == ConfigResult.FULL)

        bytes[8192] = 1
        val other = StockStore.inspect(bytes.inputStream())
        for (method in RootMethod.entries) {
            val expected = if (method == RootMethod.APATCH) Difference.OTHER else Difference.TARGET
            check(compareImages(stock, other, method) == expected)
        }

        val zip = ByteArrayOutputStream()
        ImageBackup.export(work, stock.digest, { zip }, { zip.toByteArray().inputStream() })
        val backup = zip.toByteArray()
        check(ImageBackup.matches(backup.inputStream(), stock))
        check(!ImageBackup.matches(backup.inputStream(), other))
        val restored = File(work, "restored")
        check(ImageBackup.restore(restored, backup.inputStream()) == stock)
        check(inspectKernel(restored, stock) == report)
    } finally {
        if (!work.deleteRecursively()) throw IOException("Self-test cleanup failed")
    }
}
