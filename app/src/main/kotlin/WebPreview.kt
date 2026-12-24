package com.victorious.victorroot

import org.jsoup.Jsoup
import java.io.DataInputStream
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipFile

internal data class WebPreview(val title: String, val lines: List<String>)

private fun String.label(): String = filterNot {
    it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt()
}.trim().let { if (it.length > 180) it.take(179) + "…" else it }

// Only plain text leaves the parser. Never resolve URLs, load resources or evaluate markup.
internal fun readWebPreview(zip: ZipFile): WebPreview? {
    val entry = zip.getEntry("webroot/index.html") ?: return null
    if (entry.name != "webroot/index.html" || entry.isDirectory) return null
    val unavailable = WebPreview("Page unavailable", listOf("Expected a readable UTF-8 page up to 64 KiB."))
    if (entry.size !in 1L..65536L) return unavailable
    return try {
        val bytes = ByteArray(entry.size.toInt())
        DataInputStream(zip.getInputStream(entry)).use {
            it.readFully(bytes)
            if (it.read() != -1) return unavailable
        }
        if (CRC32().apply { update(bytes) }.value != entry.crc) return unavailable
        val doc = Jsoup.parse(bytes.decodeToString(throwOnInvalidSequence = true))
        doc.select("script,style,template,iframe,svg,object,noscript,[hidden]").remove()
        val lines = mutableListOf<String>()
        for (node in doc.body().getAllElements()) {
            val kind = when (node.normalName()) {
                "h1", "h2", "h3", "h4", "h5", "h6" -> "Heading"
                "button" -> "Button"
                "label" -> "Label"
                "a" -> "Link"
                "p" -> "Text"
                else -> continue
            }
            if (lines.size == 32) {
                lines.add("More elements omitted.")
                break
            }
            val text = node.text().label()
            if (text.isNotEmpty()) lines.add("$kind · $text")
        }
        if (lines.isEmpty()) lines.add("No static labels found. This page may require JavaScript.")
        WebPreview(doc.title().label().ifEmpty { "Untitled page" }, lines)
    } catch (_: IOException) {
        unavailable
    } catch (_: IllegalArgumentException) {
        unavailable
    }
}
