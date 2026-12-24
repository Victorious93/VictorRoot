package com.victorious.victorroot

import java.io.*
import java.security.MessageDigest
import java.util.zip.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ModuleArchiveTest {
    private fun archive(vararg items: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in items) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun reviewsAndCompares(@TempDir dir: File) {
        val data = archive("module.prop" to "# note\r\nid=demo\r\nname=Demo\r\nversion=1.2\r\nauthor=A=B",
            "service.sh" to "unused", "zygisk/arm64-v8a.so" to "unused", "nested/action.sh" to "")
        val result = inspectArchive(dir, data.inputStream())
        assertEquals("demo", result.id)
        assertEquals("A=B", result.author)
        assertEquals("1.2", result.version)
        assertEquals(listOf("Native libraries", "Service script", "Shell scripts", "Zygisk files"), result.features)
        assertEquals(MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }, result.sha256)
        assertTrue(result.comparison(null).contains("No complete"))
        assertTrue(result.comparison(Snapshot(1L, mapOf("demo" to DISABLED))).contains(DISABLED))
        assertTrue(result.comparison(Snapshot(1L, mapOf("other" to PRESENT))).contains("absent"))
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun identifiesWebFilesWithEmptyPage(@TempDir dir: File) {
        val data = archive("module.prop" to "id=sample", "webroot/config.mmrl.json" to "invalid",
            "webroot/index.html" to "", "lib/classes.dex" to "", "demo.APK" to "")
        val info = inspectArchive(dir, data.inputStream())
        assertTrue(info.features.containsAll(listOf("WebUI X configuration", "WebUI start page", "DEX code", "Android packages")))
        assertEquals(5, info.paths.size)
        assertEquals(info.paths.sorted(), info.paths)
    }

    @Test fun showsOnlyStaticLabels(@TempDir dir: File) {
        val page = """<title>Demo</title><h1>Battery</h1><button>Apply</button>
            <script>alert("ignored")</script><iframe src="https://example.org"></iframe>
            <a href="file:///private">Help</a><input value="secret"><p hidden>hidden</p>"""
        val data = archive("module.prop" to "id=x", "webroot/index.html" to page)
        val preview = requireNotNull(inspectArchive(dir, data.inputStream()).webPreview)
        assertEquals("Demo", preview.title)
        assertEquals(listOf("Heading · Battery", "Button · Apply", "Link · Help"), preview.lines)
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun boundsOptionalPageWithoutLosingReview(@TempDir dir: File) {
        fun review(page: String) = inspectArchive(dir, archive(
            "module.prop" to "id=x", "webroot/index.html" to page).inputStream())
        assertEquals("Page unavailable", review("x".repeat(65537)).webPreview?.title)
        val lines = requireNotNull(review("<p>line</p>".repeat(64)).webPreview).lines
        assertEquals(33, lines.size)
        assertEquals("More elements omitted.", lines.last())
        assertNull(inspectArchive(dir, archive("module.prop" to "id=x").inputStream()).webPreview)
    }

    @Test fun rejectsInvalidMetadata(@TempDir dir: File) {
        for (prop in listOf("name=x", "id=../x", "id=x\nid=y", "id=x\nname=A\u202EB", "id=x\n#" + "a".repeat(16384))) {
            assertThrows(IllegalArgumentException::class.java) {
                inspectArchive(dir, archive("module.prop" to prop).inputStream())
            }
        }
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun rejectsAmbiguousPathsAndBrokenZip(@TempDir dir: File) {
        for (name in listOf("../service.sh", "/path", "a\\b", "MODULE.PROP", "a//b")) {
            assertThrows(IllegalArgumentException::class.java) {
                inspectArchive(dir, archive("module.prop" to "id=x", name to "test").inputStream())
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            inspectArchive(dir, archive("nested/module.prop" to "id=x").inputStream())
        }
        assertThrows(ZipException::class.java) { inspectArchive(dir, "invalid".byteInputStream()) }
        assertEquals(0, dir.listFiles()!!.size)
    }
}