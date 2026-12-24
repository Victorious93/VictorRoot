package com.victorious.victorroot

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ModuleUpdateTest {
    private fun archive(vararg items: Pair<String, String>, stored: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in items) {
                val bytes = content.toByteArray()
                val entry = ZipEntry(name)
                if (stored) {
                    entry.method = ZipEntry.STORED
                    entry.size = bytes.size.toLong()
                    entry.compressedSize = bytes.size.toLong()
                    entry.crc = CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun review(dir: File, data: ByteArray, limit: Long = CONTENT_LIMIT) =
        inspectArchive(dir, data.inputStream(), limit)

    @Test fun readsVersionCodeWithoutRejectingOddValues(@TempDir dir: File) {
        assertEquals(42L, review(dir, archive("module.prop" to "id=x\nversionCode=42")).versionCode)
        assertNull(review(dir, archive("module.prop" to "id=x\nversionCode=v2")).versionCode)
        assertNull(review(dir, archive("module.prop" to "id=x\nversionCode=-1")).versionCode)
        assertNull(review(dir, archive("module.prop" to "id=x")).versionCode)
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun listsAddedRemovedAndChangedFiles(@TempDir dir: File) {
        val old = review(dir, archive(
            "module.prop" to "id=demo\nversionCode=10", "service.sh" to "echo 1",
            "README.md" to "same", "old.txt" to "gone", "docs/" to ""))
        val new = review(dir, archive(
            "module.prop" to "id=demo\nversionCode=11", "service.sh" to "echo 2",
            "README.md" to "same", "zygisk/arm64-v8a.so" to "lib", "notes.txt" to "new"))
        assertTrue(old.filesComplete && new.filesComplete)
        assertFalse("docs/" in old.files)
        val diff = compareModules(old, new)
        assertTrue(diff.sameId)
        assertFalse(diff.identical)
        assertEquals(listOf("notes.txt", "zygisk/arm64-v8a.so"), diff.added)
        assertEquals(listOf("old.txt"), diff.removed)
        assertEquals(listOf("module.prop", "service.sh"), diff.changed)
        assertEquals(listOf("module.prop", "service.sh", "zygisk/arm64-v8a.so"), diff.sensitive)
        assertEquals(listOf("Native libraries", "Zygisk files"), diff.newFeatures)
        assertEquals("versionCode increases from 10 to 11.", diff.version)
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun reportsIdenticalAndRepackagedArchives(@TempDir dir: File) {
        val data = archive("module.prop" to "id=demo", "service.sh" to "echo")
        val same = compareModules(review(dir, data), review(dir, data))
        assertTrue(same.identical)
        assertEquals(emptyList<String>(), same.changed)
        val repacked = compareModules(review(dir, data),
            review(dir, archive("module.prop" to "id=demo", "service.sh" to "echo", stored = true)))
        assertFalse(repacked.identical)
        assertEquals(emptyList<String>(), repacked.added)
        assertEquals(emptyList<String>(), repacked.changed)
        assertEquals(emptyList<String>(), repacked.sensitive)
    }

    @Test fun skipsFilesForOtherModulesAndOversizedContent(@TempDir dir: File) {
        val a = review(dir, archive("module.prop" to "id=a", "x.sh" to "1"))
        val b = review(dir, archive("module.prop" to "id=b", "y.sh" to "2"))
        val other = compareModules(a, b)
        assertFalse(other.sameId)
        assertNull(other.added)
        assertEquals(emptyList<String>(), other.sensitive)

        val big = review(dir, archive("module.prop" to "id=a", "x.sh" to "1".repeat(64)), limit = 32)
        assertFalse(big.filesComplete)
        assertEquals("a", big.id)
        assertNull(compareModules(a, big).changed)
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun rejectsContentThatDisagreesWithTheDirectory(@TempDir dir: File) {
        val data = archive("module.prop" to "id=a", "payload.bin" to "PAYLOAD-ORIGINAL", stored = true)
        val text = String(data, Charsets.ISO_8859_1).replace("PAYLOAD-ORIGINAL", "PAYLOAD-TAMPERED")
        assertThrows(ZipException::class.java) { review(dir, text.toByteArray(Charsets.ISO_8859_1)) }
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun describesVersionChanges() {
        assertTrue(versionChange(null, null).startsWith("Neither"))
        assertTrue(versionChange(null, 3).contains("lists 3"))
        assertTrue(versionChange(3, null).contains("versionCode 3"))
        assertEquals("Both list versionCode 3.", versionChange(3, 3))
        assertTrue(versionChange(4, 3).endsWith("This is a downgrade."))
    }

    @Test fun flagsCodeAndBootFiles() {
        for (path in listOf("customize.sh", "system.prop", "sepolicy.rule", "lib/a.SO", "webroot/app.js",
                "zygisk/arm64-v8a.so", "META-INF/com/google/android/update-binary", "init/x.rc")) {
            assertTrue(isSensitivePath(path), path)
        }
        for (path in listOf("README.md", "webroot/index.html", "banner.png")) assertFalse(isSensitivePath(path), path)
    }
}
