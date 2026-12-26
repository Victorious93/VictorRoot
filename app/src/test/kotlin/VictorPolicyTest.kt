package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.concurrent.Executors

class VictorPolicyTest {
    private var now = 100L
    private val policy = VictorPolicy { now }
    private val uid = LocalAction.UID
    private val modules = LocalAction.MODULES

    private fun scan(time: Long, shizuku: Boolean = false) = inventory { id ->
        when {
            id == "me.yuki.folk" -> Status.Visible("1", time)
            shizuku && id == "moe.shizuku.privileged.api" -> Status.Visible("1")
            else -> Status.Unseen
        }
    }

    @Test fun managerUpdateCancelsBothTimersAndOpenPrompt() {
        assertFalse(policy.updateManagers(scan(1)))
        for (action in LocalAction.entries) {
            assertTrue(policy.decide(policy.request(action), Decision.FIFTEEN_MINUTES))
        }
        val request = policy.request(uid)
        assertFalse(policy.updateManagers(scan(1, true)))
        assertTrue(policy.remaining(uid) > 0)
        assertTrue(policy.updateManagers(scan(2)))
        assertFalse(policy.decide(request, Decision.ONCE))
        assertTrue(policy.updateManagers(scan(1)))
        LocalAction.entries.forEach { assertEquals(0L, policy.remaining(it)) }
        assertTrue(policy.decide(policy.request(uid), Decision.ONCE))
    }

    @Test fun lostVisibilityPreservesRestrictions() {
        policy.updateManagers(scan(1))
        policy.setBlocked(uid, true)
        policy.setOnceOnly(modules, true)
        assertTrue(policy.updateManagers(inventory { Status.Restricted }))
        assertTrue(policy.isBlocked(uid))
        assertFalse(policy.decide(policy.request(modules), Decision.FIFTEEN_MINUTES))
        assertTrue(policy.decide(policy.request(modules), Decision.ONCE))
    }

    @Test fun blockAllCancelsTimersAndPendingWithoutWeakeningSavedRules() {
        LocalAction.entries.forEach {
            assertTrue(policy.decide(policy.request(it), Decision.FIFTEEN_MINUTES))
        }
        val pending = policy.request(uid)
        policy.blockAll()
        policy.blockAll()
        assertFalse(policy.decide(pending, Decision.ONCE))
        for (action in LocalAction.entries) {
            assertTrue(policy.isBlocked(action))
            assertEquals(0L, policy.remaining(action))
            assertFalse(policy.decide(policy.request(action), Decision.ONCE))
        }
        policy.setBlocked(uid, false)
        assertTrue(policy.isBlocked(modules))
        assertTrue(policy.decide(policy.request(uid), Decision.ONCE))
        policy.setOnceOnly(uid, true)
        policy.blockAll()
        policy.setBlocked(uid, false)
        assertFalse(policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES))
        assertTrue(policy.decide(policy.request(uid), Decision.ONCE))
    }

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
