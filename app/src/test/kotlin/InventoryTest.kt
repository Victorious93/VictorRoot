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

    @Test fun distinguishesFolkPatchApplicationIdFromAPatchNamespace() {
        val folk = inventory { if (it == "me.yuki.folk") Status.Visible("1") else Status.Unseen }
        assertEquals(setOf("FolkPatch"), visibleRootManagers(folk))
        assertTrue(providerFinding(folk).observation.contains("FolkPatch"))
        val both = inventory {
            if (it in setOf("me.bmax.apatch", "me.yuki.folk", "moe.shizuku.privileged.api"))
                Status.Visible(null) else Status.Unseen
        }
        assertEquals(setOf("APatch", "FolkPatch"), visibleRootManagers(both))
        assertEquals(Level.ATTENTION, providerFinding(both).level)
    }

    @Test fun frameworkAppsStaySeparateAndFailuresAreIndependent() {
        val apps = frameworkInventory {
            if (it == "org.matrix.vector.manager") throw SecurityException()
            Status.Visible("1.2-beta")
        }
        assertEquals(listOf("Check blocked", "Visible · 1.2-beta"), apps.values.map(::frameworkLabel))
        assertTrue(frameworkManagers.none { it in managers || it.name in rootManagerNames })
        assertEquals("Not visible", frameworkLabel(Status.Unseen))
        assertEquals("Visible", frameworkLabel(Status.Visible("1\nActive")))
        assertEquals("Visible", frameworkLabel(Status.Visible(null)))
    }

    @Test fun manifestQueriesOnlyKnownPackages() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val nodes = doc.getElementsByTagName("package")
        val queried = managers + frameworkManagers
        assertEquals(queried.size, nodes.length)
        assertEquals(queried.map { it.id }.toSet(), (0 until nodes.length).map {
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
