package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class ManualReconnectPolicyTest {
    @Test fun requiresExplicitSelectionAndDisconnectedState() {
        val policy = ManualReconnectPolicy()
        assertFalse(policy.available(false, true, true, true))
        policy.selected("AA:BB")
        assertTrue(policy.available(false, true, true, true))
        assertFalse(policy.available(true, true, true, true))
        assertFalse(policy.available(false, false, true, true))
        assertFalse(policy.available(false, true, false, true))
    }

    @Test fun bluetoothOffAndOnAllowsThreeExplicitReconnectCycles() {
        val policy = ManualReconnectPolicy()
        policy.selected("AA:BB")
        repeat(3) {
            policy.userDisconnected()
            assertFalse(policy.available(false, true, true, false))
            assertTrue(policy.available(false, true, true, true))
            assertFalse(policy.available(false, false, true, true))
        }
    }

    @Test fun manualDisconnectAllowsExplicitReconnect() {
        val policy = ManualReconnectPolicy()
        policy.selected("AA:BB")
        policy.userDisconnected()
        assertEquals("AA:BB", policy.address())
        assertTrue(policy.available(false, true, true, true))
        policy.selected("CC:DD")
        assertEquals("CC:DD", policy.address())
        assertTrue(policy.available(false, true, true, true))
    }
}
