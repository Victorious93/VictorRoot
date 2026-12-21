package com.victorious.victorroot

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RootCheckTest {
    private class Stub(output: String, val exit: Int = 0, var running: Boolean = false, val expectedSeconds: Long = 20) : Process() {
        val source = ByteArrayInputStream(output.toByteArray())
        val sink = ByteArrayOutputStream()
        var killed = false
        override fun getInputStream() = source
        override fun getErrorStream() = ByteArrayInputStream(byteArrayOf())
        override fun getOutputStream() = sink
        override fun waitFor() = error("Unbounded wait")
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
            assertEquals(expectedSeconds, unit.toSeconds(timeout))
            return !running
        }
        override fun isAlive() = running
        override fun exitValue() = exit
        override fun destroy() { killed = true; running = false }
    }

    @Test fun exactSuccess() {
        assertEquals(CheckResult.GRANTED, checkRoot { Stub("0\n") })
    }

    @Test fun rejectsAmbiguousResults() {
        for (output in listOf("", "0\nwarning", "uid=0", "00", " ".repeat(513) + "0")) {
            assertEquals(CheckResult.ERROR, checkRoot { Stub(output) })
        }
        assertEquals(CheckResult.ERROR, checkRoot { Stub("0", 1) })
        assertEquals(CheckResult.ERROR, checkRoot { Stub("unknown failure", 1) })
    }

    @Test fun denialAndNonRoot() {
        assertEquals(CheckResult.DENIED, checkRoot { Stub("su: Permission denied", 1) })
        assertEquals(CheckResult.DENIED, checkRoot { Stub("10234") })
        assertEquals(CheckResult.DENIED, checkRoot { throw SecurityException() })
    }

    @Test fun distinguishesMissingFromOtherErrors() {
        assertEquals(CheckResult.UNAVAILABLE, checkRoot { throw IOException("error=2, No such file") })
        assertEquals(CheckResult.ERROR, checkRoot { throw IOException("out of resources") })
    }

    @Test fun timeoutStopsChild() {
        val child = Stub("0", running = true)
        assertEquals(CheckResult.TIMEOUT, checkRoot { child })
        assertTrue(child.killed)
    }

    @Test fun moduleScanRequiresCompleteSuccessfulOutput() {
        assertEquals(emptyList<String>(), scanModules { Stub("BEGIN\nEND\n") }?.rows)
        assertNull(scanModules { Stub("BEGIN\nEND\n", 1) })
        assertNull(scanModules { Stub("BEGIN\n", running = true) })
        assertNull(scanModules { throw SecurityException() })
        assertNull(scanModules { Stub("x".repeat(4097)) })
    }

    @Test fun recognizesMarkersAndReportsPartialResults() {
        val modules = parseModules("BEGIN\npresent:a\ndisabled:b\nremoval:c\nSKIP\nEND\n")!!
        assertEquals(listOf("a · Present", "b · Disable marker", "c · Removal pending"), modules.rows)
        assertTrue(modules.incomplete)
        assertTrue(parseModules("BEGIN\nMORE\n")!!.incomplete)
        assertFalse(parseModules("BEGIN\nEND\n")!!.incomplete)
    }

    @Test fun rejectsUnexpectedModuleResponses() {
        for (line in listOf("present:../x", "present:..", "present:a b", "warning", "present:" + "x".repeat(65))) {
            assertNull(parseModules("BEGIN\n$line\nEND\n"))
        }
        assertNull(parseModules("BEGIN\n" + "present:a\n".repeat(33) + "END\n"))
        assertNull(parseModules("BEGIN\npresent:a\n"))
    }

    @Test fun onlyRecognizedSelinuxResponsesAreShown() {
        for (mode in listOf("Enforcing", "Permissive", "Disabled")) {
            assertEquals(mode, selinuxMode { Stub("$mode\n", expectedSeconds = 2) })
        }
        assertNull(selinuxMode { Stub("Enforcing", 1, expectedSeconds = 2) })
        assertNull(selinuxMode { Stub("unknown", expectedSeconds = 2) })
        assertNull(selinuxMode { throw IOException() })
    }
}
