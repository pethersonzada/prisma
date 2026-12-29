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
    @Test fun rejectsInvalidHeader() {
        try { HciCaptureAnalyzer.analyze(ByteArray(16)); fail("Deveria rejeitar") }
        catch (_: IllegalArgumentException) {}
    }
}
