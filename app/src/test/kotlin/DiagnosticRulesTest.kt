package com.victorious.victorroot

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DiagnosticRulesTest {
    private val uid = LocalAction.UID
    private val modules = LocalAction.MODULES
    private val policy = VictorPolicy { 100L }

    @Test fun legacyAppliesToBoth() {
        val old = mapOf("required_identity" to "old")
        assertEquals(mapOf(uid to "old", modules to "old"), readRequirements(old::get))
    }

    @Test fun distinctAndClearedRequirementsSurviveReload() {
        val rules = mapOf(uid.identityKey() to "a", modules.identityKey() to "b")
        assertEquals(mapOf(uid to "a", modules to "b"), readRequirements(rules::get))
        assertEquals(mapOf(modules to "b"), readRequirements((rules - uid.identityKey())::get))
        assertTrue(readRequirements { null }.isEmpty())
    }

    @Test fun oneTimeOnlyExpiresExistingApprovalAndRejectsTimedDecisions() {
        assertTrue(policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES))
        policy.setOnceOnly(uid, true)
        assertEquals(0L, policy.remaining(uid))
        assertFalse(policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES))
        assertTrue(policy.decide(policy.request(uid), Decision.ONCE))
        assertEquals(0L, policy.remaining(uid))
        assertTrue(policy.decide(policy.request(modules), Decision.FIFTEEN_MINUTES))
        policy.setOnceOnly(uid, false)
        assertTrue(policy.decide(policy.request(uid), Decision.FIFTEEN_MINUTES))
    }

    @Test fun changingModeInvalidatesPendingAndPreservesBlock() {
        val stale = policy.request(uid)
        policy.setOnceOnly(uid, true)
        assertFalse(policy.decide(stale, Decision.ONCE))
        policy.setBlocked(uid, true)
        policy.setOnceOnly(uid, false)
        assertFalse(policy.decide(policy.request(uid), Decision.ONCE))
    }
}
