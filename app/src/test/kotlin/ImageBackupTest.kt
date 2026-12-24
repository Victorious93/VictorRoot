package com.victorious.victorroot

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ImageBackupTest {
    private fun image() = ByteArray(12288).also {
        val b = ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN)
        b.put("ANDROID!".toByteArray())
        b.putInt(8, 4096)
        b.putInt(12, 4096)
        b.putInt(20, 1584)
        b.putInt(40, 4)
    }

    @Test fun roundTripAndRepeat(@TempDir dir: File) {
        val source = StockStore.stage(dir, image().inputStream())
        val bytes = ByteArrayOutputStream()
        ImageBackup.export(dir, source.digest, { bytes }, { bytes.toByteArray().inputStream() })
        val fresh = File(dir, "new-install")
        repeat(2) {
            assertEquals(source, ImageBackup.restore(fresh, bytes.toByteArray().inputStream()))
        }
        assertArrayEquals(image(), storedImage(fresh, source.digest).readBytes())
        assertEquals(1, fresh.listFiles()!!.size)
    }

    @Test fun comparesWithoutRestoring(@TempDir dir: File) {
        val selected = StockStore.stage(dir, image().inputStream())
        val bytes = ByteArrayOutputStream()
        ImageBackup.export(dir, selected.digest, { bytes }, { bytes.toByteArray().inputStream() })
        assertTrue(storedImage(dir, selected.digest).delete())
        val different = StockStore.inspect(image().apply { this[lastIndex] = 1 }.inputStream())
        assertTrue(ImageBackup.matches(bytes.toByteArray().inputStream(), selected))
        assertFalse(ImageBackup.matches(bytes.toByteArray().inputStream(), different))
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun rejectsDamagedExport(@TempDir dir: File) {
        val source = StockStore.stage(dir, image().inputStream())
        assertThrows(IllegalArgumentException::class.java) {
            ImageBackup.export(dir, source.digest, { ByteArrayOutputStream() }, { image().inputStream() })
        }
        assertEquals(source, StockStore.recheck(dir, source.digest))
    }

    @Test fun rejectsBadHashPathsAndExtras(@TempDir dir: File) {
        val digest = StockStore.inspect(image().inputStream()).digest
        for (case in listOf("hash", "path", "extra")) {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("SHA256SUMS"))
                val value = if (case == "hash") "0".repeat(64) else digest
                zip.write("$value  original.img\n".toByteArray())
                zip.putNextEntry(ZipEntry(if (case == "path") "../original.img" else "original.img"))
                zip.write(image())
                if (case == "extra") zip.putNextEntry(ZipEntry("extra"))
            }
            assertThrows(IllegalArgumentException::class.java) {
                ImageBackup.restore(dir, out.toByteArray().inputStream())
            }
            assertThrows(IllegalArgumentException::class.java) {
                ImageBackup.matches(out.toByteArray().inputStream(), StockStore.inspect(image().inputStream()))
            }
            assertEquals(0, dir.listFiles()!!.size)
        }
    }
}