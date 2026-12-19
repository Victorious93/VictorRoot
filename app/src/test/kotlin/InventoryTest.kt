package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class InventoryTest {
    @Test fun hiddenPackagesStayUnknown() {
        assertTrue(inventory { Status.Unseen }.values.all { it == Status.Unseen })
    }

    @Test fun keepsMultipleMatchesAndIsolatesDenials() {
        val result = inventory {
            when (it) {
                "me.weishu.kernelsu" -> throw SecurityException()
                "me.bmax.apatch", "com.topjohnwu.magisk" -> Status.Visible(null)
                else -> Status.Unseen
            }
        }
        assertEquals(2, result.values.count { it is Status.Visible })
        assertEquals(1, result.values.count { it == Status.Restricted })
    }

    @Test fun manifestQueriesOnlyKnownPackages() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val nodes = doc.getElementsByTagName("package")
        assertEquals(managers.size, nodes.length)
        assertEquals(managers.map { it.id }.toSet(), (0 until nodes.length).map {
            nodes.item(it).attributes.getNamedItem("android:name").nodeValue
        }.toSet())
        assertEquals(0, doc.getElementsByTagName("uses-permission").length)
    }
}
