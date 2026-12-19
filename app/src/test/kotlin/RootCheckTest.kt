package com.victorious.victorroot

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RootCheckTest {
    private class Stub(output: String, val exit: Int = 0, var running: Boolean = false) : Process() {
        val source = ByteArrayInputStream(output.toByteArray())
        val sink = ByteArrayOutputStream()
        var killed = false
        override fun getInputStream() = source
        override fun getErrorStream() = ByteArrayInputStream(byteArrayOf())
        override fun getOutputStream() = sink
        override fun waitFor() = error("Unbounded wait")
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
            assertEquals(20L, unit.toSeconds(timeout))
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
}
