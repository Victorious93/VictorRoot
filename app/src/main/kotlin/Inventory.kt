package com.victorious.victorroot

data class Manager(val name: String, val id: String)
val managers = listOf(
    Manager("Magisk", "com.topjohnwu.magisk"),
    Manager("KernelSU", "me.weishu.kernelsu"),
    Manager("KernelSU Next", "com.rifsxd.ksunext"),
    Manager("APatch", "me.bmax.apatch"),
    Manager("FolkPatch", "me.yuki.folk"),
    Manager("SukiSU Nova", "com.sukisu.nova"),
    Manager("Shizuku", "moe.shizuku.privileged.api")
)

// Shizuku may run over ADB. Only manager visibility belongs in provider-change checks.
internal val rootManagerNames = managers.filter { manager ->
    RootMethod.entries.any { manager.id in providerManagers(it) }
}.map { it.name }.toSet()

sealed interface Status {
    data class Visible(val version: String?, val updatedAt: Long? = null) : Status
    data object Unseen : Status
    data object Restricted : Status
}

fun inventory(lookup: (String) -> Status) = managers.associateWith {
    try { lookup(it.id) } catch (_: SecurityException) { Status.Restricted }
}

// Auxiliary apps never participate in root-provider selection or persisted scans.
internal val frameworkManagers = listOf(
    Manager("Vector", "org.matrix.vector.manager"),
    Manager("LSPatch", "org.lsposed.lspatch")
)

internal fun frameworkInventory(lookup: (String) -> Status) = frameworkManagers.associateWith {
    try { lookup(it.id) } catch (_: SecurityException) { Status.Restricted }
}

internal fun frameworkLabel(status: Status): String = when (status) {
    Status.Unseen -> "Not visible"
    Status.Restricted -> "Check blocked"
    is Status.Visible -> status.version?.take(32)?.takeIf { it.matches(Regex("[a-zA-Z0-9._+ -]+")) }
        ?.let { "Visible · $it" } ?: "Visible"
}
