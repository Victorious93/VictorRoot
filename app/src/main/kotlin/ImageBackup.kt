package com.victorious.victorroot

import java.io.*
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal object ImageBackup {
    private const val IMAGE = "original.img"
    private const val CHECK = "SHA256SUMS"
    private fun record(digest: String) = "$digest  $IMAGE\n".toByteArray(Charsets.US_ASCII)

    fun export(dir: File, digest: String, write: () -> OutputStream, read: () -> InputStream): StockImage {
        val stock = StockStore.recheck(dir, digest)
        val hash = MessageDigest.getInstance("SHA-256")
        ZipOutputStream(BufferedOutputStream(DigestOutputStream(write(), hash))).use { zip ->
            zip.setLevel(0)
            zip.putNextEntry(ZipEntry(CHECK))
            zip.write(record(stock.digest))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(IMAGE))
            storedImage(dir, digest).inputStream().use { require(StockStore.inspect(it, zip) == stock) }
            zip.closeEntry()
        }
        val saved = MessageDigest.getInstance("SHA-256")
        DigestInputStream(read(), saved).use { stream ->
            val bytes = ByteArray(65536)
            var total = 0L
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val count = stream.read(bytes)
                if (count < 0) break
                total += count
                require(count > 0 && total <= stock.bytes + 1024 * 1024)
            }
        }
        require(hash.digest().contentEquals(saved.digest()))
        return stock
    }

    // Only the two fixed entries are read. Archive paths never become filesystem paths.
    private fun inspect(input: InputStream, copy: OutputStream?): StockImage =
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            require(zip.nextEntry?.name == CHECK)
            val checksum = ByteArray(record("0".repeat(64)).size)
            DataInputStream(zip).readFully(checksum)
            require(zip.read() == -1 && zip.nextEntry?.name == IMAGE)
            val image = StockStore.inspect(zip, copy)
            require(checksum.contentEquals(record(image.digest)) && zip.nextEntry == null)
            image
        }

    fun matches(input: InputStream, selected: StockImage): Boolean =
        inspect(input, null) == selected

    fun restore(dir: File, input: InputStream): StockImage {
        require(dir.isDirectory || dir.mkdirs())
        val temp = File.createTempFile("recovery-", ".tmp", dir)
        try {
            val verified = temp.outputStream().use { inspect(input, it) }
            require(temp.inputStream().use { StockStore.inspect(it) } == verified)
            val dest = storedImage(dir, verified.digest)
            if (!dest.exists()) require(temp.renameTo(dest))
            return StockStore.recheck(dir, verified.digest)
        } finally {
            temp.delete()
        }
    }
}
