package com.victorious.victorroot

/** One deep-check result in plain words. */
internal data class DeepFinding(val title: String, val level: DeepLevel, val detail: String)

internal enum class DeepLevel(val label: String) { OK("No issue seen"), INFO("Worth knowing"), ATTENTION("Needs attention"), RISK("Warning sign"), UNKNOWN("Unknown") }

/**
 * Read-only deep checks with root: boot integrity properties, writable system partitions, setuid files in system
 * partitions, `su` copies in system paths, root boot scripts and the hosts file. One fixed script, run only on a tap.
 * It changes nothing. Names it prints are filtered to a safe character set before they are shown.
 */
internal object DeepChecks {
    private const val NAMES = 8
    private val SAFE = Regex("""[A-Za-z0-9._/@+-]{1,200}""")
    private val SYSTEM_MOUNTS = setOf("/", "/system", "/vendor", "/product", "/system_ext", "/odm")

    val SCRIPT: String = buildString {
        appendLine("set -u")
        appendLine("PATH=/system/bin")
        appendLine("[ \"\$(id -u)\" = 0 ] || exit 1")
        appendLine("echo \"VB=\$(getprop ro.boot.verifiedbootstate)\"")
        appendLine("echo \"VBMETA=\$(getprop ro.boot.vbmeta.device_state)\"")
        appendLine("echo \"VERITY=\$(getprop ro.boot.veritymode)\"")
        appendLine("while read -r dev mnt fs opts rest; do")
        appendLine("  case \"\$fs\" in ext4|erofs|f2fs|squashfs) ;; *) continue ;; esac")
        appendLine("  case \",\$opts,\" in *,rw,*) echo \"RW=\$mnt\" ;; esac")
        appendLine("done < /proc/1/mounts")
        appendLine("find /system /vendor /product /system_ext -xdev -type f -perm -4000 2>/dev/null | head -n 50 | while read -r f; do echo \"SUID=\$f\"; done")
        appendLine("for f in /system/bin/su /system/xbin/su /sbin/su /vendor/bin/su /product/bin/su; do [ -e \"\$f\" ] && echo \"SU=\$f\"; done")
        appendLine("for d in /data/adb/post-fs-data.d /data/adb/service.d /data/adb/boot-completed.d; do")
        appendLine("  [ -d \"\$d\" ] || continue")
        appendLine("  for f in \"\$d\"/*; do [ -f \"\$f\" ] && echo \"BOOT=\$f\"; done")
        appendLine("done")
        appendLine("if [ -r /system/etc/hosts ]; then echo \"HOSTS=\$(wc -l < /system/etc/hosts)\"; fi")
        appendLine("exit 0")
    }

    /** Turns the script's KEY=value lines into findings. Lines with unsafe names are counted, never shown. */
    fun read(output: String?): List<DeepFinding> {
        if (output == null) return listOf(DeepFinding("Deep checks", DeepLevel.UNKNOWN, "Root didn't answer. The root manager may have denied it."))
        val values = mutableMapOf<String, MutableList<String>>()
        var hidden = 0
        for (line in output.lineSequence().take(400)) {
            val key = line.substringBefore('=', "")
            if (key !in setOf("VB", "VBMETA", "VERITY", "RW", "SUID", "SU", "BOOT", "HOSTS")) continue
            val value = line.substringAfter('=').trim()
            if (value.isEmpty()) continue
            if (!SAFE.matches(value)) { hidden++; continue }
            values.getOrPut(key) { mutableListOf() } += value
        }
        val out = mutableListOf<DeepFinding>()
        out += when (values["VB"]?.firstOrNull()) {
            "green" -> DeepFinding("Verified boot", DeepLevel.OK, "Green: the phone checked the system it started.")
            "yellow" -> DeepFinding("Verified boot", DeepLevel.ATTENTION, "Yellow: the phone started a system signed with a custom key.")
            "orange" -> DeepFinding("Verified boot", DeepLevel.ATTENTION, "Orange: the bootloader is unlocked, so the phone doesn't check what it starts. Expected when rooted, but anyone holding the phone could change the system.")
            "red" -> DeepFinding("Verified boot", DeepLevel.RISK, "Red: the phone found a problem with the system it started.")
            else -> DeepFinding("Verified boot", DeepLevel.UNKNOWN, "This phone doesn't report its verified boot state.")
        }
        values["VERITY"]?.firstOrNull()?.let { mode ->
            out += if (mode == "enforcing") {
                DeepFinding("System checking (dm-verity)", DeepLevel.OK, "On: changed system blocks are refused.")
            } else {
                DeepFinding("System checking (dm-verity)", DeepLevel.ATTENTION, "Mode is $mode, so changes to system partitions aren't blocked.")
            }
        }
        val rw = values["RW"].orEmpty().filter { it in SYSTEM_MOUNTS }.distinct()
        out += if (rw.isEmpty()) {
            DeepFinding("System partitions", DeepLevel.OK, "System partitions are mounted read-only.")
        } else {
            DeepFinding("System partitions", DeepLevel.ATTENTION, "Mounted writable: ${rw.joinToString(", ")}. Something could change system files now.")
        }
        out += names("Setuid files in system", values["SUID"], DeepLevel.ATTENTION, "No setuid files in system partitions.", "These run with their owner's power for anyone: ")
        out += names("su in system paths", values["SU"], DeepLevel.INFO, "No su in system paths.", "Your root manager may put su here. One you didn't install is a warning sign: ")
        out += names("Root boot scripts", values["BOOT"], DeepLevel.INFO, "No root scripts run at startup.", "These run as root every time the phone starts: ")
        values["HOSTS"]?.firstOrNull()?.toIntOrNull()?.let { lines ->
            out += if (lines <= 3) {
                DeepFinding("Hosts file", DeepLevel.OK, "The hosts file is the standard short one.")
            } else {
                DeepFinding("Hosts file", DeepLevel.INFO, "The hosts file has $lines lines. Ad blockers such as AdAway add these; one you didn't set up can send sites elsewhere.")
            }
        }
        if (hidden > 0) out += DeepFinding("Unusual names", DeepLevel.ATTENTION, "$hidden file names had unusual characters and aren't shown. Look at them in a root file manager.")
        return out
    }

    private fun names(title: String, items: List<String>?, level: DeepLevel, none: String, lead: String): DeepFinding {
        val list = items.orEmpty().distinct().sorted()
        if (list.isEmpty()) return DeepFinding(title, DeepLevel.OK, none)
        val more = if (list.size > NAMES) ", and ${list.size - NAMES} more" else ""
        return DeepFinding("$title (${list.size})", level, lead + list.take(NAMES).joinToString(", ") + more + ".")
    }
}
