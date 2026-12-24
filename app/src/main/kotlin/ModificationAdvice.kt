package com.victorious.victorroot

internal fun modificationAdvice(sdk: Int, system: Boolean): String = when {
    system && sdk < 27 -> "Vector-V requires Android 8.1 or later."
    !system && sdk < 28 -> "LSPatch-V requires Android 9 or later."
    sdk > 37 -> "This Android version is beyond the documented range. Check the framework release notes."
    system -> "Vector-V needs a compatible rooted setup with Magisk or KernelSU and active Zygisk. APatch support is unverified. Check recovery options before changing system modules."
    else -> "LSPatch-V embeds compatible modules in one APK. Re-signing can block normal updates or require uninstalling the original, which can erase app data. Keep the original and back up data first."
}
