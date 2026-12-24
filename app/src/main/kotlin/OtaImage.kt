package com.victorious.victorroot

import com.google.protobuf.CodedInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.tukaani.xz.SingleXZInputStream
import java.io.*
import java.util.zip.ZipInputStream

internal class OtaProblem(message: String) : IOException(message)
private fun ensure(ok: Boolean, reason: String = "Invalid or incomplete OTA data.") {
    if (!ok) throw OtaProblem(reason)
}

private const val MAX_IMAGE = 512L * 1024 * 1024
private const val MAX_STREAM = 16L * 1024 * 1024 * 1024

// AOSP update_metadata.proto. Read only the fields needed for a full partition.
private class Fields(private val data: ByteArray) {
    fun numbers(field: Int, fallback: Long = -1): Long {
        var value = fallback
        var found = false
        scan(field, 0) {
            ensure(!found)
            value = it.readUInt64()
            ensure(value >= 0)
            found = true
        }
        return value
    }

    fun one(field: Int): ByteArray {
        var bytes: ByteArray? = null
        each(field) { ensure(bytes == null); bytes = it }
        return bytes ?: throw OtaProblem("Missing OTA metadata.")
    }

    fun each(field: Int, consume: (ByteArray) -> Unit) {
        scan(field, 2) { consume(it.readByteArray()) }
    }

    private fun scan(field: Int, wire: Int, read: (CodedInputStream) -> Unit) {
        val input = CodedInputStream.newInstance(data)
        var count = 0
        while (!input.isAtEnd) {
            ensure(++count <= 100000)
            val tag = input.readTag()
            ensure((tag and 7) in listOf(0, 1, 2, 5))
            if (tag ushr 3 == field) {
                ensure((tag and 7) == wire)
                read(input)
            } else ensure(input.skipField(tag))
        }
    }
}

private data class Operation(val type: Long, val offset: Long, val length: Long, val start: Long, val size: Long)

private class Window(private val source: InputStream, var left: Long) : InputStream() {
    override fun read(): Int {
        if (left == 0L) return -1
        val value = source.read()
        if (value < 0) throw EOFException()
        left--
        return value
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (left == 0L) return -1
        val n = source.read(b, off, minOf(left, len.toLong()).toInt())
        if (n <= 0) throw EOFException()
        left -= n
        return n
    }
}

private fun checkRunning() {
    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
}

private fun discard(input: InputStream, bytes: Long, buffer: ByteArray) {
    ensure(bytes in 0..MAX_STREAM)
    var left = bytes
    while (left > 0) {
        checkRunning()
        val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
        ensure(n > 0)
        left -= n
    }
}

internal data class RomComparison(
    val partition: String, val selectedDigest: String, val romDigest: String, val build: BuildCheck
) {
    val matches: Boolean get() = selectedDigest == romDigest
}

internal object OtaImage {
    // The caller chooses the ROM partition explicitly. Never replace the selected private copy.
    fun compare(dir: File, source: InputStream, partition: String, digest: String, phone: PhoneBuild): RomComparison {
        val selected = StockStore.recheck(dir, digest)
        var build = BuildCheck.UNKNOWN
        val rom = readPartition(dir, source, partition, false) { build = compareBuild(phone, it) }
        return RomComparison(partition, selected.digest, rom.digest, build)
    }

    fun extract(
        dir: File, source: InputStream, partition: String,
        beforePayload: (ByteArray?) -> Unit = {}
    ): StockImage = readPartition(dir, source, partition, true, beforePayload)

    private fun readPartition(
        dir: File, source: InputStream, partition: String, keep: Boolean,
        beforePayload: (ByteArray?) -> Unit
    ): StockImage {
        ensure(partition == "boot" || partition == "init_boot")
        val input = BufferedInputStream(source, 65536)
        input.mark(4)
        val zip = input.read() == 80 && input.read() == 75
        input.reset()
        if (!zip) {
            beforePayload(null)
            return payload(dir, input, partition, keep)
        }
        ZipInputStream(input).use { archive ->
            val buffer = ByteArray(65536)
            var metadata: ByteArray? = null
            var skipped = 0L
            repeat(4096) {
                val entry = archive.nextEntry ?: throw OtaProblem("No payload.bin in this ZIP.")
                if (entry.name == "payload.bin") {
                    beforePayload(metadata)
                    return payload(dir, archive, partition, keep)
                }
                val capture = if (entry.name == "META-INF/com/android/metadata") {
                    ensure(metadata == null, "Duplicate OTA metadata.")
                    ByteArrayOutputStream()
                } else null
                while (true) {
                    checkRunning()
                    val n = archive.read(buffer)
                    if (n < 0) break
                    if (capture != null) {
                        ensure(capture.size() + n <= 65536, "OTA metadata exceeds 64 KiB.")
                        capture.write(buffer, 0, n)
                    }
                    skipped += n
                    ensure(skipped <= 512L * 1024 * 1024, "Select payload.bin directly for this ZIP layout.")
                }
                if (capture != null) metadata = capture.toByteArray()
            }
        }
        throw OtaProblem("Too many ZIP entries.")
    }

    private fun payload(dir: File, source: InputStream, partition: String, keep: Boolean): StockImage {
        val input = DataInputStream(source)
        ensure(input.readInt() == 0x43724155 && input.readLong() == 2L, "Select a full Android OTA ZIP or v2 payload.bin.")
        val length = input.readLong()
        val signature = input.readInt()
        ensure(length in 1L..16777216L && signature in 0..1048576)
        val manifest = Fields(ByteArray(length.toInt()).also { input.readFully(it) })
        ensure(manifest.numbers(12, 0) == 0L, "Incremental OTA unsupported. Select the full ROM.")
        val block = manifest.numbers(3, 4096)
        ensure(block in 512L..65536L && (block and (block - 1)) == 0L)
        var selected: Fields? = null
        manifest.each(13) {
            val part = Fields(it)
            if (part.one(1).contentEquals(partition.toByteArray())) {
                ensure(selected == null)
                selected = part
            }
        }
        val part = selected ?: throw OtaProblem("No $partition partition in this package.")
        part.each(6) { throw OtaProblem("Source-dependent partition. Select the full ROM.") }
        val info = Fields(part.one(7))
        val size = info.numbers(1)
        val expected = info.one(2)
        ensure(size in 4096L..MAX_IMAGE && expected.size == 32)
        val operations = mutableListOf<Operation>()
        part.each(8) {
            ensure(operations.size < 8192)
            val op = Fields(it)
            val type = op.numbers(1)
            ensure(type in listOf(0L, 1L, 6L, 8L), "Unsupported OTA operation. Use a raw image.")
            val extent = Fields(op.one(6))
            val start = extent.numbers(1)
            val count = extent.numbers(2)
            ensure(start in 0..size / block && count in 1..size / block)
            val offset = op.numbers(2, 0)
            val bytes = op.numbers(3, 0)
            ensure(offset in 0..MAX_STREAM && bytes in 0..MAX_IMAGE && offset + bytes <= MAX_STREAM)
            ensure(if (type == 6L) bytes == 0L else bytes > 0L)
            operations += Operation(type, offset, bytes, start * block, count * block)
        }
        var next = 0L
        for (op in operations.sortedBy { it.start }) {
            ensure(op.start == next)
            next += op.size
        }
        ensure(next == size)
        val buf = ByteArray(65536)
        discard(input, signature.toLong(), buf)
        val tmp = File.createTempFile("ota-", ".img", dir)
        try {
            RandomAccessFile(tmp, "rw").use { file ->
                file.setLength(size)
                var pos = 0L
                for (op in operations.sortedBy { it.offset }) {
                    if (op.type == 6L) continue // New, zero-filled file.
                    discard(input, op.offset - pos, buf)
                    val window = Window(input, op.length)
                    val reader = when (op.type) {
                        1L -> BZip2CompressorInputStream(window)
                        8L -> SingleXZInputStream(window, 65536)
                        else -> window
                    }
                    file.seek(op.start)
                    reader.use {
                        var left = op.size
                        while (left > 0) {
                            checkRunning()
                            val n = it.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                            ensure(n > 0)
                            file.write(buf, 0, n)
                            left -= n
                        }
                        ensure(it.read() == -1 && window.left == 0L)
                    }
                    pos = op.offset + op.length
                }
            }
            val result = tmp.inputStream().use { StockStore.inspect(it) }
            ensure(result.digest == expected.joinToString("") { "%02x".format(it) }, "Partition checksum mismatch. Nothing saved.")
            ensure(if (partition == "boot") result.kernel > 0 else result.kernel == 0L, "Image layout disagrees with the partition.")
            if (!keep) return result
            return tmp.inputStream().use { StockStore.stage(dir, it) }
        } finally {
            tmp.delete()
        }
    }
}
