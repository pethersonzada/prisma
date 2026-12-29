package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class IdoSettingsProtocolTest {
    private val wake = IdoSettingsProtocol.Request(IdoSettingsProtocol.Kind.WAKE, true)
    private val hr = IdoSettingsProtocol.Request(IdoSettingsProtocol.Kind.HEART_RATE, true, 300)

    @Test fun legacyPayloads() {
        assertEquals("03 28 AA 05 01 00 00 17 3B", IdoQueries.hex(IdoSettingsProtocol.legacy(wake)))
        assertEquals("03 28 55 05 01 00 00 17 3B", IdoQueries.hex(IdoSettingsProtocol.legacy(wake.copy(enabled = false))))
        assertEquals("03 25 88", IdoQueries.hex(IdoSettingsProtocol.legacy(hr)))
        assertEquals("03 25 55", IdoQueries.hex(IdoSettingsProtocol.legacy(hr.copy(enabled = false))))
    }

    @Test fun v3FrameAndCrc() {
        assertEquals(0x29B1, IdoSettingsProtocol.crc("123456789".toByteArray(), 0, 9))
        val frame = IdoSettingsProtocol.heartRate(hr, 0x1234, 0x01020304)
        assertEquals(26, frame.size)
        assertEquals("33 DA AD DA AD 01 17 00 09 00 34 12 04 03 02 01 CC 00 00 00 00 00 2C 01", IdoQueries.hex(frame.copyOf(24)))
        assertEquals(IdoSettingsProtocol.crc(frame, 1, 24), IdoSettingsProtocol.u16(frame, 24))
    }

    @Test fun legacyWaitsForAttAndIgnoresOtherCommands() {
        val exchange = IdoSettingsProtocol.Exchange(wake, null, setOf(IdoDeviceInfo.NOTIFY), IdoSettingsProtocol.legacy(wake))
        assertNull(exchange.receive(IdoDeviceInfo.NOTIFY, byteArrayOf(3, 0x25, 0)))
        val reply = ByteArray(20).apply { this[0] = 3; this[1] = 0x28 }
        assertNull(exchange.receive(IdoDeviceInfo.NOTIFY, reply))
        assertNotNull(exchange.acknowledge())
        assertNull(exchange.acknowledge())
    }

    @Test fun v3RequiresAllWritesAndMatchingSequenceAndCrc() {
        val frame = IdoSettingsProtocol.heartRate(hr, 42, 1234)
        val exchange = IdoSettingsProtocol.Exchange(hr, 42, setOf(IdoDeviceInfo.NOTIFY, IdoDeviceInfo.BULK_NOTIFY), frame)
        assertEquals(20, exchange.nextChunk!!.size)
        assertNull(exchange.acknowledge())
        assertEquals(6, exchange.nextChunk!!.size)
        val wrong = IdoSettingsProtocol.heartRate(hr, 41, 1234)
        assertNull(exchange.receive(IdoDeviceInfo.BULK_NOTIFY, wrong))
        assertNull(exchange.receive(IdoDeviceInfo.BULK_NOTIFY, frame.copyOf().apply { this[24] = (this[24].toInt() xor 1).toByte() }))
        assertNull(exchange.receive(IdoDeviceInfo.NOTIFY, frame))
        // Synthetic response, split with the observed continuation prefix.
        assertNull(exchange.receive(IdoDeviceInfo.BULK_NOTIFY, frame.copyOfRange(0, 20)))
        assertNull(exchange.receive(IdoDeviceInfo.BULK_NOTIFY, byteArrayOf(0x33) + frame.copyOfRange(20, 26)))
        assertNotNull(exchange.acknowledge())
        assertNull(exchange.nextChunk)
    }
}
