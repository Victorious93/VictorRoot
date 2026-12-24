package com.victorious.victorroot

// Offline comparison of two reviewed module ZIPs. Both archives stay untrusted input:
// nothing here installs, extracts or runs their contents.
internal data class ModuleUpdate(
    val sameId: Boolean,
    val identical: Boolean,
    val version: String,
    // Null when either archive could not be fully hashed.
    val added: List<String>?,
    val removed: List<String>?,
    val changed: List<String>?,
    val newFeatures: List<String>,
    val droppedFeatures: List<String>
) {
    // Added or changed files that run code or affect boot. These deserve a closer look first.
    val sensitive: List<String>
        get() = ((added ?: emptyList()) + (changed ?: emptyList())).filter(::isSensitivePath).sorted()
}

private val sensitiveNames = setOf(
    "customize.sh", "post-fs-data.sh", "service.sh", "boot-completed.sh", "post-mount.sh",
    "action.sh", "uninstall.sh", "sepolicy.rule", "system.prop", "module.prop",
    "META-INF/com/google/android/update-binary", "META-INF/com/google/android/updater-script"
)
private val sensitiveExtensions = setOf("sh", "so", "dex", "apk", "jar", "js", "mjs", "rc")

internal fun isSensitivePath(path: String): Boolean =
    path in sensitiveNames || path.startsWith("zygisk/") ||
        path.substringAfterLast('/').substringAfterLast('.', "").lowercase() in sensitiveExtensions

internal fun versionChange(old: Long?, new: Long?): String = when {
    old == null && new == null -> "Neither module.prop lists a numeric versionCode."
    old == null -> "The reviewed ZIP lists no numeric versionCode. The other lists $new."
    new == null -> "The reviewed ZIP lists versionCode $old. The other lists no numeric versionCode."
    new > old -> "versionCode increases from $old to $new."
    new == old -> "Both list versionCode $old."
    else -> "versionCode decreases from $old to $new. This is a downgrade."
}

internal fun compareModules(old: ModuleArchive, new: ModuleArchive): ModuleUpdate {
    val sameId = old.id == new.id
    val newFeatures = (new.features - old.features.toSet()).sorted()
    val droppedFeatures = (old.features - new.features.toSet()).sorted()
    val version = versionChange(old.versionCode, new.versionCode)
    if (!sameId || !old.filesComplete || !new.filesComplete) {
        return ModuleUpdate(sameId, old.sha256 == new.sha256, version, null, null, null, newFeatures, droppedFeatures)
    }
    val added = (new.files.keys - old.files.keys).sorted()
    val removed = (old.files.keys - new.files.keys).sorted()
    val changed = old.files.keys.intersect(new.files.keys).filter { old.files[it] != new.files[it] }.sorted()
    return ModuleUpdate(true, old.sha256 == new.sha256, version, added, removed, changed, newFeatures, droppedFeatures)
}
