package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.concurrent.Executors

class VictorPolicyTest {
    private var now = 100L
    private val policy = VictorPolicy { now }
    private val uid = LocalAction.UID
    private val modules = LocalAction.MODULES

    @Test fun onceIsNotReusable() {
        val request = policy.request(uid)
        assertTrue(policy.decide(request, Decision.ONCE))
        assertFalse(policy.decide(request, Decision.FIFTEEN_MINUTES))
        assertEquals(0L, policy.remaining(uid))
    }

    @Test fun denialTimeoutAndReplacementInvalidatePrompts() {
        val old = policy.request(modules)
        val active = policy.request(uid)
        assertFalse(policy.decide(old, Decision.ONCE))
        assertFalse(policy.decide(active, Decision.DENY))
        assertFalse(policy.decide(active, Decision.ONCE))
        val pending = policy.request(uid)
        now += 60_000
        assertFalse(policy.decide(pending, Decision.FIFTEEN_MINUTES))
        assertEquals(0L, policy.remaining(uid))
    }

    @Test fun grantExpiresWithoutSlidingOrCrossingActions() {
        assertTrue(policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES))
        assertEquals(0L, policy.remaining(modules))
        now += 899_999
        assertEquals(1L, policy.remaining(uid))
        now++
        assertEquals(0L, policy.remaining(uid))
    }

    @Test fun revokeAndClockRollbackFailClosed() {
        policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES)
        val pending = policy.request(modules)
        policy.revoke(modules)
        assertFalse(policy.decide(pending, Decision.ONCE))
        assertEquals(900_000L, policy.remaining(uid))
        policy.revoke(uid)
        assertEquals(0L, policy.remaining(uid))
        policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES)
        now--
        assertEquals(0L, policy.remaining(uid))
    }

    @Test fun concurrentAnswersOnlyConsumeOnce() {
        val request = policy.request(uid)
        val pool = Executors.newFixedThreadPool(4)
        try {
            val answers = List(16) { pool.submit<Boolean> { policy.decide(request, Decision.ONCE) } }
            assertEquals(1, answers.count { it.get() })
        } finally { pool.shutdownNow() }
    }
}
