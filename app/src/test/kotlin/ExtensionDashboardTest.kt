package com.victorious.victorroot

import com.victorious.extensions.Content
import com.victorious.extensions.PackageSource
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ExtensionDashboardTest {
    private fun file(name: String) = PackageSource(name) {
        requireNotNull(javaClass.getResourceAsStream("/extensions/$name"))
    }

    @Test fun demoUsesRealSdk() {
        val items = reviewExtensions(demoFiles.reversed().map(::file))
        assertEquals(listOf("demo.health", "demo.night", "demo.review"), items.map { it.id })
        assertTrue(items[0].content is Content.Card)
        assertTrue(items[1].content is Content.Theme)
        assertEquals(listOf("toolbox.summary", "modules.summary"), (items[2].content as Content.Flow).steps)
        assertTrue(items.all { it.host == "VictorRoot" && it.sha256.length == 64 })
    }

    @Test fun invalidBatchesFailAsAWhole() {
        for (names in listOf(listOf("review.vflow"), listOf("archive.vext"), listOf("plugins.vflow"),
            listOf("health.vext", "health.vext"), listOf("health.vext", "archive.vext"))) {
            assertThrows(IllegalArgumentException::class.java) { reviewExtensions(names.map(::file)) }
        }
    }

    @Test fun summariesOnlyUseSuppliedCounts() {
        assertTrue(summaryText("modules.summary", "tools", null).contains("No complete"))
        assertTrue(summaryText("modules.summary", null, 0).contains("0 module"))
        assertEquals("tools", summaryText("toolbox.summary", "tools", null))
        assertEquals("Unsupported request", summaryText("unknown", "tools", 7))
    }
}
