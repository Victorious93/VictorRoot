package com.victorious.victorroot

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest

internal enum class RootMethod(val label: String, val requirement: String) {
    MAGISK("Magisk", "This path checks raw boot or init_boot images with a ramdisk. Recovery, vendor_boot and Samsung AP packages need separate handling."),
    KERNELSU("KernelSU", "This path checks a generic ramdisk for LKM mode. Kernel compatibility and KMI must be verified separately. GKI kernel replacement is a different path."),
    APATCH("APatch", "Select the original boot.img containing the kernel. Never use init_boot. Architecture and kernel symbol support still require separate checks.")
}

internal data class StockImage(val version: Int, val kernel: Long, val ramdisk: Long, val bytes: Long, val digest: String,
    val page: Long, val kernelHash: String?, val ramdiskHash: String?
) {
    fun assessment(method: RootMethod): String = when {
        method == RootMethod.APATCH && kernel == 0L -> "Blocked · APatch needs a kernel-bearing boot.img."
        method != RootMethod.APATCH && ramdisk == 0L -> "Blocked · No ramdisk here. Check whether the stock firmware has a separate init_boot image."
        kernel == 0L -> "Ramdisk-only layout. Confirm this is the matching stock init_boot.img."
        else -> "Kernel present. Confirm the partition and firmware match this device."
    }
}

internal object StockStore {
    private const val MAX = 512L * 1024 * 1024

    fun inspect(input: InputStream, copy: OutputStream? = null): StockImage {
        val hash = MessageDigest.getInstance("SHA-256")
        val block = ByteArray(65536)
        val header = ByteArray(4096)
        var filled = 0
        while (filled < header.size) {
            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
            val n = input.read(header, filled, header.size - filled)
            require(n > 0) { "Short header." }
            filled += n
        }
        require(header.copyOf(8).contentEquals("ANDROID!".toByteArray())) {
            "Expected a raw Android boot image."
        }
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        fun field(offset: Int) = buffer.getInt(offset).toLong() and 0xffffffffL
        val version = buffer.getInt(40)
        require(version in 0..4) { "Unsupported Android header version." }
        val modern = version >= 3
        val page = if (modern) 4096L else field(36)
        require(page in 2048L..65536L && (page and (page - 1)) == 0L) { "Invalid boot page size." }
        if (modern) require(field(20) == (if (version == 4) 1584L else 1580L)) { "Invalid header length." }
        if (version in 1..2) require(field(1644) == (if (version == 2) 1660L else 1648L)) { "Invalid legacy header length." }
        val kernel = field(8)
        val ramdisk = field(if (modern) 12 else 16)
        require(kernel > 0 || (version == 4 && ramdisk > 0)) { "Missing kernel or init_boot payload." }
        fun padded(size: Long) = ((size + page - 1) / page) * page
        var needed = page + padded(kernel) + padded(ramdisk)
        if (!modern) needed += padded(field(24))
        if (version in 1..2) needed += padded(field(1632))
        if (version == 2) needed += padded(field(1648))
        if (version == 4) needed += field(1580)
        require(needed <= MAX)
        val kernelDigest = MessageDigest.getInstance("SHA-256")
        val ramdiskDigest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        fun consume(bytes: ByteArray, n: Int) {
            require(n > 0 && total + n <= MAX)
            fun section(start: Long, size: Long, target: MessageDigest) {
                val from = maxOf(total, start)
                val until = minOf(total + n, start + size)
                if (until > from) target.update(bytes, (from - total).toInt(), (until - from).toInt())
            }
            section(page, kernel, kernelDigest)
            section(page + padded(kernel), ramdisk, ramdiskDigest)
            hash.update(bytes, 0, n)
            copy?.write(bytes, 0, n)
            total += n
        }
        // A legacy 2 KiB page can place part of the kernel inside this first buffer.
        consume(header, header.size)
        while (true) {
            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
            val n = input.read(block)
            if (n < 0) break
            consume(block, n)
        }
        require(total >= needed) { "Truncated boot image." }
        fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
        return StockImage(version, kernel, ramdisk, total, hash.hex(), page,
            if (kernel > 0) kernelDigest.hex() else null,
            if (ramdisk > 0) ramdiskDigest.hex() else null)
    }

    @Synchronized
    fun recheck(dir: File, digest: String): StockImage =
        storedImage(dir, digest).inputStream().use { inspect(it) }.also { require(it.digest == digest) }

    @Synchronized
    fun export(dir: File, digest: String, open: () -> OutputStream, read: () -> InputStream): StockImage {
        val expected = recheck(dir, digest)
        open().use { out ->
            storedImage(dir, digest).inputStream().use { require(inspect(it, out) == expected) }
        }
        require(read().use { inspect(it) } == expected)
        return expected
    }

    @Synchronized
    fun stage(dir: File, input: InputStream): StockImage {
        val candidate = File.createTempFile("candidate-", ".img", dir)
        try {
            val source = candidate.outputStream().use { out ->
                inspect(input, out).also { out.fd.sync() }
            }
            val verified = candidate.inputStream().use { inspect(it) }
            require(source == verified) { "Copy verification failed." }
            val target = File(dir, "stock-${verified.digest}.img")
            if (target.exists()) {
                require(target.inputStream().use { inspect(it) } == verified) { "Existing copy is damaged." }
            } else {
                Files.move(candidate.toPath(), target.toPath(), ATOMIC_MOVE)
            }
            return verified
        } finally {
            candidate.delete()
        }
    }
}

internal fun nordTarget(model: String, device: String): Boolean =
    device.equals("avicii", ignoreCase = true) || model.uppercase() in setOf("AC2001", "AC2003", "ONEPLUS AC2001", "ONEPLUS AC2003")

internal fun storedImage(dir: File, digest: String): File {
    require(digest.matches(Regex("[0-9a-f]{64}")))
    return File(dir, "stock-$digest.img")
}

internal enum class Difference(val message: String) {
    SAME("Identical files. No new patch detected."),
    LAYOUT("Header, page size or partition layout differs. Check the image pair."),
    NO_TARGET("The required payload is absent for this method."),
    OTHER("An unexpected payload changed. Review both images."),
    UNCHANGED("The target payload is unchanged despite other file differences."),
    TARGET("The expected payload changed. This does not establish patch validity or bootability.")
}

internal fun compareImages(stock: StockImage, candidate: StockImage, method: RootMethod): Difference {
    if (stock.digest == candidate.digest) return Difference.SAME
    if (stock.version != candidate.version || stock.page != candidate.page ||
        (stock.kernel == 0L) != (candidate.kernel == 0L) ||
        (stock.ramdisk == 0L) != (candidate.ramdisk == 0L)) return Difference.LAYOUT
    val kernelTarget = method == RootMethod.APATCH
    if ((if (kernelTarget) stock.kernel else stock.ramdisk) == 0L) return Difference.NO_TARGET
    val kernelChanged = stock.kernelHash != candidate.kernelHash
    val ramdiskChanged = stock.ramdiskHash != candidate.ramdiskHash
    if (if (kernelTarget) ramdiskChanged else kernelChanged) return Difference.OTHER
    return if (kernelChanged || ramdiskChanged) Difference.TARGET else Difference.UNCHANGED
}
