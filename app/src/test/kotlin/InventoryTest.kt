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
        // The optional catalog is the only network user; no other permission may slip in.
        val permissions = doc.getElementsByTagName("uses-permission")
        assertEquals(listOf("android.permission.INTERNET"), (0 until permissions.length).map {
            permissions.item(it).attributes.getNamedItem("android:name").nodeValue
        })
        assertEquals("false", (doc.getElementsByTagName("application").item(0) as org.w3c.dom.Element)
            .getAttribute("android:usesCleartextTraffic"))
    }
}
