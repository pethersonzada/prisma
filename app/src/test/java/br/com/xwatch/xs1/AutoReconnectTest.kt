package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class AutoReconnectTest {
    @Test fun boundedOptInAndCancel() {
        val policy = AutoReconnect()
        assertNull(policy.nextDelay())
        policy.arm(true)
        assertEquals(listOf(5000L,10000L,20000L,40000L,60000L), List(5) { policy.nextDelay() })
        assertNull(policy.nextDelay())
        policy.ready()
        assertEquals(5000L, policy.nextDelay())
        policy.cancel()
        assertNull(policy.nextDelay())
    }
    @Test fun controlFrames() {
        assertArrayEquals(byteArrayOf(6,4,0), IdoControlProtocol.findWatch(true))
        assertArrayEquals(byteArrayOf(6,4,1), IdoControlProtocol.findWatch(false))
        assertEquals("03 02 00 AA 00 07 1E 00 00", IdoQueries.hex(IdoControlProtocol.alarm(0,true,7,30)))
    }
    @Test(expected = IllegalArgumentException::class) fun invalidAlarm() { IdoControlProtocol.alarm(0,true,24,0) }
}
