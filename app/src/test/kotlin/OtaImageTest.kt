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

    private val phone = PhoneBuild("avicii", "brand/rom/avicii:16/build/id:user/test-keys", "1234")
    private val fields = "pre-device=other|avicii\npost-build=other|${phone.fingerprint}\npost-build-incremental=1234\n"

    @Test fun checksExactTargetFields() {
        fun outcome(s: String) = compareBuild(phone, s.toByteArray())
        assertEquals(BuildCheck.MATCH, outcome(fields.replace("\n", "\r\n")))
        assertEquals(BuildCheck.DEVICE, outcome(fields.replace("|avicii", "|avicii2")))
        assertEquals(BuildCheck.FINGERPRINT, outcome(fields.replace(":16/", ":15/")))
        assertEquals(BuildCheck.INCREMENTAL, outcome(fields.replace("1234", "01234")))
        assertEquals(BuildCheck.UNKNOWN, outcome(fields.substringBefore("post-build-incremental")))
        assertEquals(BuildCheck.UNKNOWN, compareBuild(phone.copy(device = "unknown"), fields.toByteArray()))
        assertEquals(BuildCheck.INVALID, outcome(fields + "pre-device=avicii"))
        assertEquals(BuildCheck.INVALID, outcome(fields.replace("other|", "|")))
        assertEquals(BuildCheck.INVALID, compareBuild(phone, byteArrayOf(0xff.toByte())))
    }

    private fun rom(metadata: String, late: Boolean = false): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun add(name: String, content: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
            val path = "META-INF/com/android/metadata"
            if (!late) add(path, metadata.toByteArray())
            add("payload.bin", payload())
            if (late) add(path, metadata.toByteArray())
        }
        return bytes.toByteArray()
    }

    @Test fun buildGateRunsBeforeStaging(@TempDir dir: File) {
        fun strict(bytes: ByteArray) = OtaImage.extract(dir, bytes.inputStream(), "boot") {
            if (compareBuild(phone, it) != BuildCheck.MATCH) throw OtaProblem("Not matched")
        }
        for (input in listOf(payload(), rom(fields, true), rom(fields.replace("1234", "5678")), rom("x".repeat(65537)))) {
            assertThrows(OtaProblem::class.java) { strict(input) }
            assertTrue(dir.listFiles()!!.isEmpty())
        }
        assertEquals(12288L, strict(rom(fields)).bytes)
    }

    @Test fun comparisonSeparatesPartitionAndPhoneMatches(@TempDir dir: File) {
        val selected = OtaImage.extract(dir, payload().inputStream(), "boot")
        fun compare(input: ByteArray, part: String = "boot") =
            OtaImage.compare(dir, input.inputStream(), part, selected.digest, phone)
        val same = compare(rom(fields))
        assertTrue(same.matches)
        assertEquals(BuildCheck.MATCH, same.build)
        val otherBuild = compare(rom(fields.replace("1234", "5678")))
        assertTrue(otherBuild.matches)
        assertEquals(BuildCheck.INCREMENTAL, otherBuild.build)
        val other = compare(payload(part = "init_boot"), "init_boot")
        assertFalse(other.matches)
        assertEquals(BuildCheck.UNKNOWN, other.build)
        assertEquals("init_boot", other.partition)
        assertEquals(selected, StockStore.recheck(dir, selected.digest))
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun comparisonRejectsCorruptionWithoutStaging(@TempDir dir: File) {
        val selected = OtaImage.extract(dir, payload().inputStream(), "boot")
        assertThrows(OtaProblem::class.java) {
            OtaImage.compare(dir, payload(bad = true).inputStream(), "boot", selected.digest, phone)
        }
        assertEquals(1, dir.listFiles()!!.size)
        storedImage(dir, selected.digest).writeBytes(ByteArray(16))
        assertThrows(IllegalArgumentException::class.java) {
            OtaImage.compare(dir, payload().inputStream(), "boot", selected.digest, phone)
        }
        assertEquals(16L, storedImage(dir, selected.digest).length())
    }

    @Test fun advisoryCheckStillAllowsOfflineInspection(@TempDir dir: File) {
        var status: BuildCheck? = null
        val bytes = rom(fields.replace("1234", "other"))
        OtaImage.extract(dir, bytes.inputStream(), "boot") { status = compareBuild(phone, it) }
        assertEquals(BuildCheck.INCREMENTAL, status)
        assertEquals(1, dir.listFiles()!!.size)
    }
}
