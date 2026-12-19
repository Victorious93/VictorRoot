package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class RootCheckTest {
    private class FakeProcess(
        private val finishes: Boolean = true,
        private val exit: Int = 0,
        private val out: String = "",
    ) : CheckProcess {
        var destroyed = false
        var waitedMs = -1L
        override fun waitFor(timeoutMs: Long): Boolean { waitedMs = timeoutMs; return finishes }
        override fun exitValue() = exit
        override fun output(): InputStream = ByteArrayInputStream(out.toByteArray())
        override fun destroy() { destroyed = true }
    }

    private fun run(process: FakeProcess, seen: MutableList<List<String>> = mutableListOf()) =
        checkRoot({ seen += it; process }, timeoutMs = 1234)

    @Test fun runsOnlyTheFixedCommand() {
        val seen = mutableListOf<List<String>>()
        run(FakeProcess(out = "0\n"), seen)
        assertEquals(listOf(listOf("su", "-c", "id -u")), seen)
    }

    @Test fun uidZeroIsGranted() {
        val p = FakeProcess(out = "0\n")
        assertEquals(RootCheck.Granted, run(p))
        assertTrue(p.destroyed)
        assertEquals(1234, p.waitedMs)
    }

    @Test fun nonZeroExitIsDenied() {
        assertEquals(RootCheck.Denied, run(FakeProcess(exit = 1, out = "Permission denied\n")))
    }

    @Test fun missingSuIsUnavailable() {
        assertEquals(RootCheck.Unavailable, checkRoot({ throw IOException("error=2, No such file or directory") }))
    }

    @Test fun timeoutKillsTheProcess() {
        val p = FakeProcess(finishes = false)
        assertEquals(RootCheck.TimedOut, run(p))
        assertTrue(p.destroyed)
    }

    @Test fun exitZeroWithoutRootIsAFailureNotAGrant() {
        val result = run(FakeProcess(out = "10123\n"))
        assertTrue(result is RootCheck.Failed)
        assertTrue((result as RootCheck.Failed).reason.contains("10123"))
    }

    @Test fun outputIsCapped() {
        assertEquals(MAX_OUTPUT_BYTES, readCapped(ByteArrayInputStream(ByteArray(10_000) { 'x'.code.toByte() })).length)
    }

    @Test fun noisyStderrBeforeUidStillCountsAsGranted() {
        assertEquals(RootCheck.Granted, run(FakeProcess(out = "warning: something\n0\n")))
    }
}
