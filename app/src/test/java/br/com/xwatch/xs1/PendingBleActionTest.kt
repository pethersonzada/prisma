package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class PendingBleActionTest {
    @Test fun resumesRequestedInspectionOnlyOnce() {
        val pending = PendingBleAction()
        pending.request(PendingBleAction.Action.Inspect("AA:BB"))
        assertEquals(PendingBleAction.Action.Inspect("AA:BB"), pending.consume(true))
        assertNull(pending.consume(true))
    }

    @Test fun deniedPermissionDropsRequest() {
        val pending = PendingBleAction()
        pending.request(PendingBleAction.Action.Scan)
        assertNull(pending.consume(false))
        assertNull(pending.consume(true))
    }

    @Test fun newestActionReplacesOldRequest() {
        val pending = PendingBleAction()
        pending.request(PendingBleAction.Action.Scan)
        pending.request(PendingBleAction.Action.Inspect("CC:DD"))
        assertEquals(PendingBleAction.Action.Inspect("CC:DD"), pending.consume(true))
    }

    @Test fun cancellationClearsRequest() {
        val pending = PendingBleAction()
        pending.request(PendingBleAction.Action.Scan)
        pending.clear()
        assertNull(pending.consume(true))
    }
}
