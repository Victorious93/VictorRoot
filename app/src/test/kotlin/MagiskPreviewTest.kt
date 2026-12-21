package com.victorious.victorroot

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MagiskPreviewTest {
    private fun image() = ByteArray(12288).also { bytes ->
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.put("ANDROID!".toByteArray())
        b.putInt(8, 4096)
        b.putInt(12, 4096)
        b.putInt(20, 1584)
        b.putInt(40, 4)
    }

    @Test fun onlyExpectedChangeIsExported(@TempDir dir: File) {
        val source = image()
        val original = StockStore.stage(dir, source.inputStream())
        val bytes = ByteArrayOutputStream()
        val pair = patchCopy(dir, original.digest, { work ->
            val copy = File(work, "input.img")
            val edited = copy.readBytes()
            edited[8192] = 42
            File(work, "new-boot.img").writeBytes(edited)
            copy.delete()
        }, { bytes }, { bytes.toByteArray().inputStream() })
        assertEquals(Difference.TARGET, compareImages(original, pair.second, RootMethod.MAGISK))
        assertArrayEquals(source, storedImage(dir, original.digest).readBytes())
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun rejectsKernelChangesAndMissingOutput(@TempDir dir: File) {
        val source = StockStore.stage(dir, image().inputStream())
        for (offset in listOf(-1, 0, 4096)) {
            assertThrows(PatchProblem::class.java) {
                patchCopy(dir, source.digest, { work ->
                    if (offset >= 0) {
                        val bytes = image()
                        if (offset > 0) bytes[offset] = 1
                        File(work, "new-boot.img").writeBytes(bytes)
                    }
                }, { error("unexpected export") }, { error("unexpected read") })
            }
            assertEquals(1, dir.listFiles()!!.size)
        }
    }

    @Test fun rejectsWrongReadback(@TempDir dir: File) {
        val source = StockStore.stage(dir, image().inputStream())
        assertThrows(PatchProblem::class.java) {
            patchCopy(dir, source.digest, { work ->
                File(work, "new-boot.img").writeBytes(image().also { it[8192] = 1 })
            }, { ByteArrayOutputStream() }, { image().inputStream() })
        }
        assertEquals(1, dir.listFiles()!!.size)
    }
}
