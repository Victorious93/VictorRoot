package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class LocalBlocksTest {
    private val policy = VictorPolicy { 100L }
    private val uid = LocalAction.UID
    private val scan = LocalAction.MODULES

    @Test fun blockingInvalidatesPendingAndNewRequests() {
        val request = policy.request(uid)
        policy.setBlocked(uid, true)
        assertFalse(policy.decide(request, Decision.ONCE))
        assertFalse(policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES))
        assertTrue(policy.isBlocked(uid))
        assertEquals(0L, policy.remaining(uid))
    }

    @Test fun unblockingDoesNotReviveAnApproval() {
        assertTrue(policy.decide(policy.request(scan), Decision.FIFTEEN_MINUTES))
        policy.setBlocked(scan, true)
        policy.setBlocked(scan, false)
        assertFalse(policy.isBlocked(scan))
        assertEquals(0L, policy.remaining(scan))
        assertTrue(policy.decide(policy.request(scan), Decision.ONCE))
    }

    @Test fun blockingOneActionPreservesTheOther() {
        assertTrue(policy.decide(policy.request(scan), Decision.FIFTEEN_MINUTES))
        policy.setBlocked(uid, true)
        assertEquals(900000L, policy.remaining(scan))
        assertFalse(policy.isBlocked(scan))
        policy.revoke(uid)
        assertTrue(policy.isBlocked(uid))
    }

    @Test fun localDecisionsRoundTripThroughBoundedLog() {
        val events = LocalAction.entries.flatMap { action -> LocalEvent.entries.map { action.event(it) } }
        assertEquals(events.size, events.distinct().size)
        assertTrue(events.all { it.name.startsWith("LOCAL_") })
        val records = events.mapIndexed { i, event -> LogEntry(i.toLong(), event) }
        assertEquals(records, decodeEvents(encodeEvents(records)))
        assertEquals(MAX_EVENTS, decodeEvents(encodeEvents(List(100) { records.first() })).size)
    }
}
