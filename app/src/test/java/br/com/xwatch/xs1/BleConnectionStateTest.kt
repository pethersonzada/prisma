package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class BleConnectionStateTest {
    @Test fun normalReadLifecycle() {
        val machine = BleConnectionState()
        listOf(BleConnectionState.Event.CONNECT, BleConnectionState.Event.CONNECTED,
            BleConnectionState.Event.SERVICES_READY, BleConnectionState.Event.READ,
            BleConnectionState.Event.FINISH_READ, BleConnectionState.Event.CLOSED).forEach {
            assertTrue(machine.dispatch(it))
        }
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
    @Test fun rejectsRepeatedClosedEvent() {
        val state = BleConnectionState()
        assertFalse(state.dispatch(BleConnectionState.Event.CLOSED))
    }
}
