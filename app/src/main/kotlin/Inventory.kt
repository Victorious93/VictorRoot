package com.victorious.victorroot

data class Manager(val name: String, val id: String)
val managers = listOf(
    Manager("Magisk", "com.topjohnwu.magisk"),
    Manager("KernelSU", "me.weishu.kernelsu"),
    Manager("KernelSU Next", "com.rifsxd.ksunext"),
    Manager("APatch", "me.bmax.apatch"),
    Manager("SukiSU Nova", "com.sukisu.nova"),
    Manager("Shizuku", "moe.shizuku.privileged.api")
)

sealed interface Status {
    data class Visible(val version: String?) : Status
    data object Unseen : Status
    data object Restricted : Status
}

fun inventory(lookup: (String) -> Status) = managers.associateWith {
    try { lookup(it.id) } catch (_: SecurityException) { Status.Restricted }
}
