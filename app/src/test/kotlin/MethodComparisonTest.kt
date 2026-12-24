package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class MethodComparisonTest {
    private val stock = StockImage(4, 4096, 4096, 12288, "original", 4096, "k", "r")

    @Test fun checksPayloadsIndependently() {
        val ramdiskOnly = stock.copy(kernel = 0, kernelHash = null)
        val kernelOnly = stock.copy(ramdisk = 0, ramdiskHash = null)
        fun suitable(image: StockImage) = compareMethods(image, null, false, true)
            .filter { it.present }.map { it.method }.toSet()
        assertEquals(setOf(RootMethod.MAGISK, RootMethod.KERNELSU), suitable(ramdiskOnly))
        assertEquals(setOf(RootMethod.APATCH), suitable(kernelOnly))
        assertTrue(compareMethods(stock, null, true, false).all { it.difference == null })
    }

    @Test fun distinguishesKernelChangeFromSharedRamdiskChange() {
        fun results(candidate: StockImage) = compareMethods(stock, candidate, false, true)
            .associate { it.method to it.difference }
        val ramdisk = results(stock.copy(digest = "second", ramdiskHash = "changed"))
        assertEquals(Difference.TARGET, ramdisk[RootMethod.MAGISK])
        assertEquals(Difference.TARGET, ramdisk[RootMethod.KERNELSU])
        assertEquals(Difference.OTHER, ramdisk[RootMethod.APATCH])
        val kernel = results(stock.copy(digest = "second", kernelHash = "changed"))
        assertEquals(Difference.TARGET, kernel[RootMethod.APATCH])
        assertEquals(Difference.OTHER, kernel[RootMethod.KERNELSU])
        assertTrue(results(stock).values.all { it == Difference.SAME })
    }
}
