package com.victorious.victorroot

// Session only. A new source invalidates earlier evidence even if its bytes are identical.
internal data class ImageEvidence(
    val digest: String?,
    val importedBuild: BuildCheck? = null,
    val reference: String = "",
    val rom: RomComparison? = null,
    val backup: String? = null,
    val externalConfig: String? = null
) {
    fun afterTask(selected: String?, newSource: Boolean, build: BuildCheck?): ImageEvidence {
        if (selected == null) return ImageEvidence(null)
        if (newSource || digest != selected || build != null) return ImageEvidence(selected, build)
        return copy(rom = rom?.takeIf { it.selectedDigest == selected })
    }
}
