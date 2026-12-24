package com.victorious.victorroot

internal data class MethodComparison(
    val method: RootMethod,
    val target: String,
    val present: Boolean,
    val limitation: String,
    val difference: Difference?
)

internal fun compareMethods(stock: StockImage, other: StockImage?, engine: Boolean, arm64: Boolean) =
    RootMethod.entries.map { method ->
        val kernel = method == RootMethod.APATCH
        val present = (if (kernel) stock.kernel else stock.ramdisk) > 0L
        val limitation = when {
            !present -> stock.assessment(method)
            method == RootMethod.MAGISK -> if (engine) "Magisk-V file preview available. Check the source digest first."
                else "File preview requires the Magisk-V ARM64 build."
            !arm64 -> "ARM64 support unconfirmed. Inspection only."
            method == RootMethod.KERNELSU -> "LKM inspection only. Compare the running kernel, boot image and module."
            else -> "APatch-V inspection only. Confirm boot.img and check the matching kernel configuration."
        }
        MethodComparison(method, if (kernel) "Kernel" else "Ramdisk", present, limitation,
            other?.let { compareImages(stock, it, method) })
    }
