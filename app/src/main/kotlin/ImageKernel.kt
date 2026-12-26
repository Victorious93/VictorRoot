package com.victorious.victorroot

import java.io.*
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream
import org.tukaani.xz.SingleXZInputStream

// Keep all decoder reads within the kernel payload, even when a decoder reads ahead.
private class Payload(input: InputStream, var remaining: Long) : FilterInputStream(input) {
    override fun read(): Int {
        if (remaining == 0L) return -1
        val value = super.read()
        if (value < 0) throw EOFException()
        remaining--
        return value
    }

    override fun read(bytes: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (remaining == 0L) return -1
        val n = super.read(bytes, off, minOf(remaining, len.toLong()).toInt())
        if (n <= 0) throw EOFException()
        remaining -= n
        return n
    }
}

private fun checkScan() {
    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
}

internal data class KernelReport(val release: String?, val config: ConfigResult?, val format: String)

// Linux kernel/configs.c stores a gzip member between two eight-byte markers.
// Retain only the bounded member and the last seven characters between reads.
private class EmbeddedConfig {
    private var tail = ""
    private var started = false
    private var ended = false
    private var invalid = false
    private val bytes = ByteArrayOutputStream()

    fun accept(chunk: String) {
        if (invalid) return
        val text = tail + chunk
        var pos = 0
        while (true) {
            val start = text.indexOf("IKCFG_ST", pos)
            val end = text.indexOf("IKCFG_ED", pos)
            val next = if (start < 0) end else if (end < 0) start else minOf(start, end)
            val until = if (next < 0) maxOf(pos, text.length - 7) else next
            if (started && !ended) {
                if (bytes.size() + until - pos > 2 * 1024 * 1024) {
                    invalid = true
                    return
                }
                bytes.write(text.substring(pos, until).toByteArray(Charsets.ISO_8859_1))
            }
            if (next < 0) {
                tail = text.substring(until)
                return
            }
            if (next == start && !started) started = true
            else if (next == end && started && !ended) ended = true
            else {
                invalid = true
                return
            }
            pos = next + 8
        }
    }

    fun result(): ConfigResult? {
        if (!started && !invalid) return null
        if (invalid || !ended) return ConfigResult.UNKNOWN
        return try {
            GZIPInputStream(bytes.toByteArray().inputStream()).use { inspectConfig(it) }
        } catch (e: InterruptedIOException) {
            throw e
        } catch (_: IOException) {
            ConfigResult.UNKNOWN
        } catch (_: IllegalArgumentException) {
            ConfigResult.UNKNOWN
        }
    }
}

internal fun kernelBanner(input: InputStream, size: Long, expected: String,
                          limit: Long = 128L * 1024 * 1024): String? =
    scanKernel(input, size, expected, limit)?.release

internal fun scanKernel(input: InputStream, size: Long, expected: String,
                        limit: Long = 128L * 1024 * 1024): KernelReport? {
    if (size !in 2L..limit) return null
    val hash = MessageDigest.getInstance("SHA-256")
    val source = DigestInputStream(Payload(input, size), hash).buffered(32768)
    source.mark(6)
    val header = List(6) { source.read() }
    source.reset()
    val (format, decoder) = when {
        header.take(2) == listOf(31, 139) -> "gzip" to GZIPInputStream(source, 32768)
        header == listOf(253, 55, 122, 88, 90, 0) -> "XZ" to SingleXZInputStream(source, 65536)
        header.take(4) == listOf(4, 34, 77, 24) -> "LZ4 frame" to FramedLZ4CompressorInputStream(source)
        header.take(4) == listOf(2, 33, 76, 24) -> return null // legacy LZ4
        else -> "Raw scan" to source
    }
    val config = EmbeddedConfig()
    var conflict = false
    val buffer = ByteArray(32768)
    val banner = Regex("""Linux version (\d{1,3}\.\d{1,3}\.\d+[A-Za-z0-9._+-]{0,120})[ \t]""")
    var tail = ""
    var result: String? = null
    var total = 0L
    try {
        while (true) {
            checkScan()
            val n = decoder.read(buffer)
            if (n < 0) break
            total += n
            if (total > limit) return null
            val text = String(buffer, 0, n, Charsets.ISO_8859_1)
            config.accept(text)
            val chunk = tail + text
            for (match in banner.findAll(chunk)) {
                val release = match.groupValues[1]
                if (result != null && result != release) conflict = true
                result = release
            }
            tail = chunk.takeLast(192)
        }
        // Include any kernel padding or appended data in the stored section hash.
        while (source.read(buffer) >= 0) checkScan()
        if (hash.digest().joinToString("") { "%02x".format(it) } != expected) throw IOException()
        return KernelReport(if (conflict) null else result, config.result(), format)
    } finally {
        decoder.close()
    }
}

internal fun inspectKernel(dir: File, image: StockImage): KernelReport? {
    val expected = image.kernelHash ?: return null
    return storedImage(dir, image.digest).inputStream().use { input ->
        input.channel.position(image.page)
        scanKernel(input, image.kernel, expected)
    }
}

internal fun kernelSummary(phone: String, release: String, module: String?): String {
    val image = kernelCheck(release)
    val running = kernelCheck(phone)
    val selected = module?.let { kernelCheck(it) }
    val known = listOfNotNull(running.target, image.target, selected?.target)
    val verdict = when {
        known.distinct().size > 1 -> "Conflicting kernel targets. Do not use these files together."
        phone.isNotBlank() && phone != "Unknown" && phone != release ->
            "Image and phone releases differ. Verify the exact ROM build."
        running.target == null || image.target == null -> "Cannot confirm a shared kernel target."
        selected == null -> "Inspect a module to compare all three targets."
        selected.target == null -> "Module target unresolved."
        module != release -> "Target labels agree but the module and image releases differ. Verify the exact module build."
        else -> "All three target labels agree. Compatibility and bootability remain unverified."
    }
    return "Image kernel · $release\nImage target · " + (image.target ?: image.reason) + "\n" + verdict
}
