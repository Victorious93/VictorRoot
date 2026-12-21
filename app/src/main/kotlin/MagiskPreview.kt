package com.victorious.victorroot

import android.content.Context
import android.os.Build
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.TimeUnit

internal const val ENGINE_REV = "abfc69364d5b8b9ea39c4cd2f0b3e13c534bc3d6"
private val tools = listOf("magiskboot", "magiskinit", "magisk", "init-ld")

internal fun bundledEngine(context: Context): Boolean = try {
    Build.SUPPORTED_ABIS.contains("arm64-v8a") &&
        tools.all { File(context.applicationInfo.nativeLibraryDir, "lib$it.so").canExecute() } &&
        context.assets.open("magisk-v/revision").bufferedReader().use { it.readLine() == ENGINE_REV }
} catch (_: IOException) { false }

internal class PatchProblem(message: String) : IOException(message)

internal fun verifyPatch(original: StockImage, output: StockImage) {
    if (compareImages(original, output, RootMethod.MAGISK) != Difference.TARGET ||
        output.ramdiskHash == null || output.bytes > original.bytes) {
        throw PatchProblem("Unexpected image layout, payload change or output size. No candidate exported.")
    }
}

// The engine only sees private, fixed file names. It never receives the source URI or destination.
internal fun patchCopy(
    dir: File, digest: String, engine: (File) -> Unit,
    write: () -> OutputStream, read: () -> InputStream
): Pair<StockImage, StockImage> {
    val original = StockStore.recheck(dir, digest)
    if (original.ramdisk == 0L) throw PatchProblem("A ramdisk is required.")
    val work = Files.createTempDirectory(dir.toPath(), "patch-").toFile()
    try {
        val input = File(work, "input.img")
        storedImage(dir, digest).copyTo(input)
        require(input.inputStream().use { StockStore.inspect(it) } == original)
        engine(work)
        val output = File(work, "new-boot.img")
        if (Files.isSymbolicLink(output.toPath()) || !output.isFile) throw PatchProblem("No candidate image produced.")
        val candidate = output.inputStream().use { StockStore.inspect(it) }
        verifyPatch(original, candidate)
        require(StockStore.recheck(dir, digest) == original)
        write().use { stream ->
            require(output.inputStream().use { StockStore.inspect(it, stream) } == candidate)
        }
        if (read().use { StockStore.inspect(it) } != candidate) throw PatchProblem("Export readback failed.")
        return original to candidate
    } finally {
        Files.walk(work.toPath()).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}

internal fun runMagiskPreview(context: Context, work: File) {
    if (!bundledEngine(context)) throw PatchProblem("This APK does not include the ARM64 engine.")
    val libs = File(context.applicationInfo.nativeLibraryDir)
    fun prepare(folder: File) {
        tools.forEach { name ->
            Files.createSymbolicLink(File(folder, name).toPath(), File(libs, "lib$name.so").toPath())
        }
    }
    fun run(folder: File, vararg args: String): Int {
        val builder = ProcessBuilder(*args).directory(folder).redirectErrorStream(true)
            .redirectOutput(File("/dev/null"))
        builder.environment().apply {
            put("BOOTMODE", "true")
            put("KEEPVERITY", "true")
            put("KEEPFORCEENCRYPT", "true")
            put("PATCHVBMETAFLAG", "false")
            put("RECOVERYMODE", "false")
            put("LEGACYSAR", "false")
        }
        val process = builder.start()
        try {
            process.outputStream.close()
            if (!process.waitFor(120, TimeUnit.SECONDS)) throw PatchProblem("Engine timed out.")
            return process.exitValue()
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
    fun inspect(file: String, target: String, expected: Int) {
        val folder = File(work, target)
        if (!folder.mkdir()) throw IOException()
        prepare(folder)
        val boot = File(libs, "libmagiskboot.so").absolutePath
        if (run(folder, boot, "unpack", "../$file") != 0 ||
            !File(folder, "ramdisk.cpio").isFile ||
            run(folder, boot, "cpio", "ramdisk.cpio", "test") != expected) {
            throw PatchProblem(if (expected == 0) "Unsupported or already modified ramdisk." else "Magisk ramdisk check failed.")
        }
    }
    inspect("input.img", "before", 0)
    prepare(work)
    for (asset in listOf("boot_patch.sh", "util_functions.sh")) {
        context.assets.open("magisk-v/$asset").use { input ->
            File(work, asset).outputStream().use { input.copyTo(it) }
        }
    }
    if (run(work, "/system/bin/sh", "./boot_patch.sh", "input.img") != 0) {
        throw PatchProblem("Magisk-V could not repack this image.")
    }
    inspect("new-boot.img", "after", 1)
}
