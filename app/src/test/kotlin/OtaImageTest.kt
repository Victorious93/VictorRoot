package com.victorious.victorroot

import com.google.protobuf.CodedOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OtaImageTest {
    private fun proto(write: CodedOutputStream.() -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        val output = CodedOutputStream.newInstance(bytes)
        output.write()
        output.flush()
        return bytes.toByteArray()
    }

    private fun payload(type: Int = 0, part: String = "boot", minor: Long = 0, bad: Boolean = false,
        overlap: Boolean = false): ByteArray {
        val img = ByteArray(12288)
        val header = ByteBuffer.wrap(img).order(ByteOrder.LITTLE_ENDIAN)
        header.put("ANDROID!".toByteArray())
        header.putInt(40, 4)
        header.putInt(20, 1584)
        header.putInt(8, if (part == "boot") 4096 else 0)
        header.putInt(12, 4096)
        img[4096] = 42
        val blob = ByteArrayOutputStream()
        val sink: OutputStream = when (type) {
            1 -> BZip2CompressorOutputStream(blob)
            8 -> XZOutputStream(blob, LZMA2Options(1))
            else -> blob
        }
        sink.use { it.write(img, 0, 8192) }
        val manifest = proto {
            writeUInt64(12, minor)
            writeByteArray(13, proto {
                writeString(1, part)
                writeByteArray(7, proto {
                    writeUInt64(1, img.size.toLong())
                    writeByteArray(2, if (bad) ByteArray(32) else MessageDigest.getInstance("SHA-256").digest(img))
                })
                writeByteArray(8, proto {
                    writeEnum(1, type)
                    writeUInt64(2, 4)
                    writeUInt64(3, blob.size().toLong())
                    writeByteArray(6, proto { writeUInt64(1, 0); writeUInt64(2, 2) })
                })
                writeByteArray(8, proto {
                    writeEnum(1, 6)
                    writeByteArray(6, proto { writeUInt64(1, if (overlap) 1 else 2); writeUInt64(2, 1) })
                })
            })
        }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeBytes("CrAU")
            it.writeLong(2)
            it.writeLong(manifest.size.toLong())
            it.writeInt(2)
            it.write(manifest)
            it.writeShort(0)
            it.writeInt(123)
            it.write(blob.toByteArray())
        }
        return bytes.toByteArray()
    }

    @Test fun reconstructsCompressedAndRawOperations(@TempDir dir: File) {
        val results = listOf(0, 1, 8).map { OtaImage.extract(dir, payload(it).inputStream(), "boot") }
        assertEquals(1, results.distinct().size)
        assertEquals(12288L, results.first().bytes)
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun readsZipWithoutExtractingOtherEntries(@TempDir dir: File) {
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use {
            it.putNextEntry(ZipEntry("META-INF/test"))
            it.write(17)
            it.closeEntry()
            it.putNextEntry(ZipEntry("payload.bin"))
            it.write(payload(part = "init_boot"))
            it.closeEntry()
        }
        assertEquals(0L, OtaImage.extract(dir, zip.toByteArray().inputStream(), "init_boot").kernel)
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun rejectsBadPackagesWithoutSaving(@TempDir dir: File) {
        for (data in listOf(payload(minor = 1), payload(bad = true), payload(part = "init_boot"),
            payload(overlap = true), payload(4), payload().copyOf(100), ByteArray(24))) {
            assertThrows(IOException::class.java) { OtaImage.extract(dir, data.inputStream(), "boot") }
            assertTrue(dir.listFiles()!!.isEmpty())
        }
        assertThrows(IOException::class.java) { OtaImage.extract(dir, payload().inputStream(), "../boot") }
    }
}
