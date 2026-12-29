package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class HciCaptureAnalyzerTest {
    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun capture(packet: ByteArray): ByteArray =
        "btsnoop\u0000".toByteArray() + be32(1) + be32(1002) +
            be32(packet.size) + be32(packet.size) + be32(0) + be32(0) +
            ByteArray(8) + packet

    @Test fun countsCompleteAttPacket() {
        val packet = byteArrayOf(2, 1, 0, 5, 0, 1, 0, 4, 0, 10)
        val result = HciCaptureAnalyzer.analyze(capture(packet))
        assertEquals(1, result.records)
        assertEquals(1, result.acl)
        assertEquals(1, result.att[10])
    }
    @Test fun ignoresEvents() {
        assertTrue(HciCaptureAnalyzer.analyze(capture(byteArrayOf(4, 1, 2))).att.isEmpty())
    }
    @Test fun mapsUuid16FromFindInformationResponse() {
        val packet = byteArrayOf(2, 1, 0, 10, 0, 6, 0, 4, 0,
            5, 1, 0x25, 0, 0xF1.toByte(), 0x0A)
        val result = HciCaptureAnalyzer.analyze(capture(packet))
        assertEquals("0x0AF1", result.uuids["0x0025"])
        assertEquals(1, result.att[5])
    }
    @Test fun mapsUuid128FromFindInformationResponse() {
        val uuid = ByteArray(16) { it.toByte() }
        val packet = byteArrayOf(2, 1, 0, 24, 0, 20, 0, 4, 0,
            5, 2, 0x25, 0) + uuid
        val result = HciCaptureAnalyzer.analyze(capture(packet))
        assertEquals("0f0e0d0c0b0a09080706050403020100", result.uuids["0x0025"])
    }
    @Test fun countsWriteByHandleWithoutPayload() {
        val packet = byteArrayOf(2, 1, 0, 8, 0, 4, 0, 4, 0,
            0x52, 0x25, 0, 0x66)
        val result = HciCaptureAnalyzer.analyze(capture(packet))
        assertEquals(1, result.handles["0x0025 / opcode 0x52"])
        assertFalse(result.display().contains("0x66"))
    }
    @Test fun rejectsInvalidHeader() {
        try { HciCaptureAnalyzer.analyze(ByteArray(16)); fail("Deveria rejeitar") }
        catch (_: IllegalArgumentException) {}
    }
}
