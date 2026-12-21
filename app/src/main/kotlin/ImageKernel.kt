package com.victorious.victorroot

import java.io.*
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

// Keep all decoder reads within the kernel payload, even when gzip reads ahead.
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

internal fun kernelBanner(input: InputStream, size: Long, expected: String,
                          limit: Long = 128L * 1024 * 1024): String? {
    if (size !in 2L..limit) return null
    val hash = MessageDigest.getInstance("SHA-256")
    val source = DigestInputStream(Payload(input, size), hash).buffered(32768)
    source.mark(2)
    val gzip = source.read() == 31 && source.read() == 139
    source.reset()
    val decoder = if (gzip) GZIPInputStream(source, 32768) else source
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
            val chunk = tail + String(buffer, 0, n, Charsets.ISO_8859_1)
            for (match in banner.findAll(chunk)) {
                val release = match.groupValues[1]
                if (result != null && result != release) return null
                result = release
            }
            tail = chunk.takeLast(192)
        }
        // Include any kernel padding or appended data in the stored section hash.
        while (source.read(buffer) >= 0) checkScan()
        if (hash.digest().joinToString("") { "%02x".format(it) } != expected) throw IOException()
        return result
    } finally {
        decoder.close()
    }
}

internal fun inspectKernel(dir: File, image: StockImage): String? {
    val expected = image.kernelHash ?: return null
    return storedImage(dir, image.digest).inputStream().use { input ->
        input.channel.position(image.page)
        kernelBanner(input, image.kernel, expected)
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
        else -> "All three target labels agree. Compatibility and bootability remain unverified."
    }
    return "Image kernel · $release\nImage target · " + (image.target ?: image.reason) + "\n" + verdict
}
