package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class BleConnectionStateTest {
    @Test fun normalReadLifecycleAllowsRepeatedReadsWithoutDisconnecting() {
        val machine = BleConnectionState()
        listOf(BleConnectionState.Event.CONNECT, BleConnectionState.Event.CONNECTED,
            BleConnectionState.Event.SERVICES_READY).forEach {
            assertTrue(machine.dispatch(it))
        }
        repeat(3) {
            assertTrue(machine.dispatch(BleConnectionState.Event.READ))
            assertEquals(BleConnectionState.State.READING, machine.state)
            assertTrue(machine.dispatch(BleConnectionState.Event.FINISH_READ))
            assertEquals(BleConnectionState.State.READY, machine.state)
        }
        assertTrue(machine.dispatch(BleConnectionState.Event.DISCONNECT))
        assertTrue(machine.dispatch(BleConnectionState.Event.CLOSED))
        assertEquals(BleConnectionState.State.DISCONNECTED, machine.state)
    }

    @Test fun rejectsOutOfOrderAndConcurrentOperations() {
        val machine = BleConnectionState()
        assertFalse(machine.dispatch(BleConnectionState.Event.READ))
        assertTrue(machine.dispatch(BleConnectionState.Event.CONNECT))
        assertFalse(machine.dispatch(BleConnectionState.Event.CONNECT))
        assertFalse(machine.dispatch(BleConnectionState.Event.SERVICES_READY))
        assertEquals(BleConnectionState.State.CONNECTING, machine.state)
    }

    @Test fun cancellationAndLateEventsDoNotRestartConnection() {
        val machine = BleConnectionState()
        machine.dispatch(BleConnectionState.Event.CONNECT)
        assertTrue(machine.dispatch(BleConnectionState.Event.DISCONNECT))
        assertFalse(machine.dispatch(BleConnectionState.Event.CONNECTED))
        machine.dispatch(BleConnectionState.Event.CLOSED)
        assertFalse(machine.dispatch(BleConnectionState.Event.SERVICES_READY))
        assertEquals(BleConnectionState.State.DISCONNECTED, machine.state)
    }
    @Test fun failedDiscoveryCanDisconnectAndReconnect() {
        val state = BleConnectionState()
        assertTrue(state.dispatch(BleConnectionState.Event.CONNECT))
        assertTrue(state.dispatch(BleConnectionState.Event.CONNECTED))
        assertTrue(state.dispatch(BleConnectionState.Event.DISCONNECT))
        assertFalse(state.dispatch(BleConnectionState.Event.SERVICES_READY))
        assertTrue(state.dispatch(BleConnectionState.Event.CLOSED))
        assertTrue(state.dispatch(BleConnectionState.Event.CONNECT))
        assertEquals(BleConnectionState.State.CONNECTING, state.state)
    }

    @Test fun closedDuringReadPreventsLateCompletion() {
        val state = BleConnectionState()
        listOf(BleConnectionState.Event.CONNECT, BleConnectionState.Event.CONNECTED,
            BleConnectionState.Event.SERVICES_READY, BleConnectionState.Event.READ,
            BleConnectionState.Event.CLOSED).forEach { assertTrue(state.dispatch(it)) }
        assertFalse(state.dispatch(BleConnectionState.Event.FINISH_READ))
        assertEquals(BleConnectionState.State.DISCONNECTED, state.state)
    }

    @Test fun alertsOnlyAfterServicesReadyAndNotDuringManualDisconnect() {
        val machine = BleConnectionState()
        assertFalse(machine.canAlertOnLoss)
        machine.dispatch(BleConnectionState.Event.CONNECT)
        assertFalse(machine.canAlertOnLoss)
        machine.dispatch(BleConnectionState.Event.CONNECTED)
        assertFalse(machine.canAlertOnLoss)
        machine.dispatch(BleConnectionState.Event.SERVICES_READY)
        assertTrue(machine.canAlertOnLoss)
        machine.dispatch(BleConnectionState.Event.READ)
        assertTrue(machine.canAlertOnLoss)
        machine.dispatch(BleConnectionState.Event.DISCONNECT)
        assertFalse(machine.canAlertOnLoss)
        machine.dispatch(BleConnectionState.Event.CLOSED)
        assertFalse(machine.canAlertOnLoss)
        machine.dispatch(BleConnectionState.Event.CONNECT)
        assertFalse(machine.canAlertOnLoss)
    }

    @Test fun rejectsRepeatedClosedEvent() {
        val state = BleConnectionState()
        assertFalse(state.dispatch(BleConnectionState.Event.CLOSED))
    }
}
