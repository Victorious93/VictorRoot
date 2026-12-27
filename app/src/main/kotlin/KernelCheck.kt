package com.victorious.victorroot

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

// KernelSU-V aa2bf79f, build-lkm.yml and userspace/ksud/src/boot_patch.rs
private val targets = setOf(
    "android12-5.10", "android13-5.10", "android13-5.15", "android14-5.15",
    "android14-6.1", "android15-6.6", "android16-6.12", "android17-6.18-kg5", "android17-6.18-kg6"
)

internal data class KernelCheck(val target: String?, val reason: String)

internal fun kernelCheck(release: String): KernelCheck {
    fun unknown() = KernelCheck(null, "Cannot determine the kernel module interface from this release.")
    if (release.length > 256) return unknown()
    val version = Regex("""^(\d{1,3})\.(\d{1,3})\.\d+(?=[-+._]|$)""").find(release) ?: return unknown()
    val (major, minor) = version.destructured
    if (major.toInt() < 5 || (major == "5" && minor.toInt() < 10))
        return KernelCheck(null, "Below the 5.10 minimum for this fork’s loadable module path.")
    val tag = Regex("""(?:^|[-._])(android\d+)(?:-(\d+))?(?=[-+._]|$)""")
        .findAll(release).singleOrNull() ?: return unknown()
    val key = tag.groupValues[1] + "-" + major + "." + minor
    val target = if (key == "android17-6.18") {
        val generation = tag.groupValues[2].toUIntOrNull() ?: return unknown()
        key + if (generation >= 6u) "-kg6" else "-kg5"
    } else key
    return if (target in targets) KernelCheck(target, "Listed in the fork’s build matrix.")
        else KernelCheck(null, "No module target for $target in the pinned build matrix.")
}

internal data class ModuleInspection(val release: String, val digest: String)

internal fun inspectModuleFile(input: InputStream): ModuleInspection {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    val release = moduleRelease(java.security.DigestInputStream(input, digest))
    return ModuleInspection(release, digest.digest().joinToString("") { "%02x".format(it) })
}

// Only read section metadata from a bounded, uncompressed ELF64 ARM64 relocatable file.
internal fun moduleRelease(input: InputStream): String {
    val out = ByteArrayOutputStream()
    val chunk = ByteArray(32768)
    while (true) {
        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
        val count = input.read(chunk)
        if (count < 0) break
        require(count > 0 && out.size() + count <= 16 * 1024 * 1024)
        out.write(chunk, 0, count)
    }
    val data = out.toByteArray()
    val elf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    fun short(pos: Int) = elf.getShort(pos).toInt() and 65535
    fun offset(pos: Int) = elf.getLong(pos).also { require(it in 0L..data.size.toLong()) }.toInt()
    require(data.size >= 64 && elf.getInt(0) == 0x464c457f && short(4) == 258 && data[6].toInt() == 1)
    require(short(16) == 1 && short(18) == 183 && elf.getInt(20) == 1 && short(52) == 64 && short(58) == 64)
    val table = offset(40)
    val count = short(60)
    val names = short(62)
    require(table >= 64 && count in 2..8192 && names in 1 until count && table + count * 64 <= data.size)
    fun section(index: Int, type: Int, max: Int): Pair<Int, Int> {
        val header = table + index * 64
        require(elf.getInt(header + 4) == type)
        val start = offset(header + 24)
        val length = offset(header + 32)
        require(length in 1..max && start + length <= data.size && data[start + length - 1].toInt() == 0)
        return start to length
    }
    val (base, size) = section(names, 3, 1024 * 1024)
    val label = ".modinfo\u0000".toByteArray()
    val index = (1 until count).singleOrNull { i ->
        val name = elf.getInt(table + i * 64)
        require(name in 0 until size)
        name <= size - label.size && label.indices.all { data[base + name + it] == label[it] }
    } ?: throw IllegalArgumentException()
    val (start, length) = section(index, 1, 128 * 1024)
    val fields = String(data, start, length, Charsets.US_ASCII).split('\u0000')
    require(fields.singleOrNull { it.startsWith("name=") } == "name=kernelsu")
    val magic = fields.singleOrNull { it.startsWith("vermagic=") } ?: throw IllegalArgumentException()
    val release = magic.removePrefix("vermagic=").substringBefore(' ')
    require(release.matches(Regex("""[A-Za-z0-9._+-]{1,128}""")))
    return release
}

internal fun compareModule(device: KernelCheck, release: String): String {
    val module = kernelCheck(release)
    val result = when {
        device.target == null || module.target == null -> "Cannot confirm a shared build target."
        device.target != module.target -> "Different build targets. Do not use this module."
        else -> "Same build target only. Signatures, kernel symbols and loadability remain unverified."
    }
    return "Module kernel · $release\nModule target · " + (module.target ?: module.reason) + "\n" + result
}
