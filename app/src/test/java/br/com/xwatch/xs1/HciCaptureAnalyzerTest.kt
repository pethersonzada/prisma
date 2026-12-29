package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class HciCaptureAnalyzerTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun be32(v: Int) = bytes(v ushr 24, v ushr 16, v ushr 8, v)
    private fun le16(v: Int) = bytes(v, v ushr 8)
    private fun record(packet: ByteArray, incoming: Boolean = false, dropped: Int = 0): ByteArray =
        be32(packet.size) + be32(packet.size) + be32(if (incoming) 1 else 0) + be32(dropped) +
            ByteArray(8) + packet

    private fun capture(vararg records: ByteArray): ByteArray =
        "btsnoop\u0000".toByteArray() + be32(1) + be32(1002) +
            records.fold(byteArrayOf()) { all, record -> all + record }

    private fun l2cap(att: ByteArray, cid: Int = 4) = le16(att.size) + le16(cid) + att
    private fun acl(handle: Int, pb: Int, fragment: ByteArray) =
        bytes(2) + le16(handle or (pb shl 12)) + le16(fragment.size) + fragment
    private fun att(handle: Int, incoming: Boolean, pdu: ByteArray, pb: Int = 2) =
        record(acl(handle, pb, l2cap(pdu)), incoming)
    private fun findInfo(handle: Int, uuid: Int) = bytes(0x05, 1) + le16(handle) + le16(uuid)
    private fun readByType(type: Int = 0x2803) = bytes(0x08, 1, 0, 0xFF, 0xFF) + le16(type)
    private fun characteristic(declaration: Int, value: Int, uuid: ByteArray) =
        le16(declaration) + bytes(0x02) + le16(value) + uuid

    private fun HciCaptureAnalyzer.ConnectionSummary.remote() = servers.single { it.remote }

    @Test fun highlightsLargeWritesWithoutPayloadOrOtaGuess() {
        val records = listOf(att(1, true, findInfo(0x25, 0x0AF1))) +
            List(25) { att(1, false, bytes(0x52, 0x25, 0) + ByteArray(50) { 0x77 }) }
        val summary = HciCaptureAnalyzer.analyze(capture(*records.toTypedArray()))
        val traffic = summary.connections.single().remote().traffic.values.single()
        assertEquals(25, traffic.packets)
        assertEquals(1250L, traffic.bytes)
        assertEquals(50, traffic.largest)
        assertTrue(summary.display().contains("transferência candidata"))
        assertFalse(summary.display().contains("0x77"))
    }

    @Test fun countsCompleteAttPacket() {
        val result = HciCaptureAnalyzer.analyze(capture(att(1, false, bytes(0x0A, 0x25, 0), pb = 0)))
        assertEquals(1, result.records)
        assertEquals(1, result.acl)
        assertEquals(1, result.connections.single().att[0x0A])
    }

    @Test fun ignoresEventsAndOtherL2capChannels() {
        val capture = capture(
            record(bytes(4, 1, 2)),
            record(acl(1, 3, l2cap(bytes(0x05, 1, 0x25, 0, 0xF1, 0x0A), cid = 6)))
        )
        assertTrue(HciCaptureAnalyzer.analyze(capture).connections.single().att.isEmpty())
    }

    @Test fun mapsUuid16FromFindInformationResponse() {
        val result = HciCaptureAnalyzer.analyze(capture(att(1, true, findInfo(0x25, 0x0AF1))))
        val connection = result.connections.single()
        assertEquals("0x0AF1", connection.remote().uuids["0x0025"])
        assertEquals(1, connection.att[5])
    }

    @Test fun mapsUuid128FromFindInformationResponse() {
        val uuid = ByteArray(16) { it.toByte() }
        val result = HciCaptureAnalyzer.analyze(capture(att(1, true, bytes(5, 2, 0x25, 0) + uuid)))
        assertEquals("0f0e0d0c0b0a09080706050403020100", result.connections.single().remote().uuids["0x0025"])
    }

    @Test fun countsWriteByHandleWithoutPayload() {
        val result = HciCaptureAnalyzer.analyze(capture(att(1, false, bytes(0x52, 0x25, 0, 0x66))))
        assertEquals(1, result.connections.single().remote().handles["0x0025 / opcode 0x52"])
        assertFalse(result.display().contains("0x66"))
    }

    @Test fun isolatesIdenticalGattHandlesAcrossConnectionsAndServerRoles() {
        val result = HciCaptureAnalyzer.analyze(capture(
            att(0x0123, true, findInfo(0x25, 0x0AF1)),
            att(0x0456, true, findInfo(0x25, 0x0AF2)),
            att(0x0123, false, findInfo(0x25, 0x180F)),
            att(0x0123, false, bytes(0x52, 0x25, 0, 0x11)),
            att(0x0456, true, bytes(0x1B, 0x25, 0, 0x22))
        ))
        assertEquals(2, result.connectionCount)
        val (one, two) = result.connections
        assertEquals(3, one.acl)
        assertEquals(2, two.acl)
        assertEquals("0x0AF1", one.remote().uuids["0x0025"])
        assertEquals("0x0AF2", two.remote().uuids["0x0025"])
        assertEquals("0x180F", one.servers.single { !it.remote }.uuids["0x0025"])
        assertEquals(mapOf("0x0025 / opcode 0x52" to 1), one.remote().handles)
        assertEquals(mapOf("0x0025 / opcode 0x1B" to 1), two.remote().handles)
        assertFalse(result.display().contains("0x0123"))
        assertFalse(result.display().contains("0x0456"))
    }

    @Test fun resetsConnectionOnDisconnectionAndDoesNotCompleteOldFragments() {
        val pdu = l2cap(findInfo(0x26, 0x0AF7))
        val result = HciCaptureAnalyzer.analyze(capture(
            att(1, true, findInfo(0x25, 0x0AF1)),
            record(acl(1, 2, pdu.copyOfRange(0, 6)), true),
            record(bytes(4, 5, 4, 0, 1, 0, 0x13), true),
            record(acl(1, 1, pdu.copyOfRange(6, pdu.size)), true),
            att(1, true, findInfo(0x25, 0x0AF2))
        ))
        assertEquals(2, result.connectionCount)
        val (old, fresh) = result.connections
        assertEquals(mapOf("0x0025" to "0x0AF1"), old.remote().uuids)
        assertEquals(mapOf("0x0025" to "0x0AF2"), fresh.remote().uuids)
        assertEquals(1, old.discarded)
        assertEquals(1, fresh.discarded)
    }

    @Test fun reconstructsInterleavedFragmentsByConnectionAndDirection() {
        val remote = l2cap(findInfo(0x25, 0x0AF1))
        val local = l2cap(findInfo(0x25, 0x180F))
        val other = l2cap(findInfo(0x25, 0x0AF2))
        val result = HciCaptureAnalyzer.analyze(capture(
            record(acl(1, 2, remote.copyOfRange(0, 5)), true),
            record(acl(1, 0, local.copyOfRange(0, 7))),
            record(acl(2, 2, other.copyOfRange(0, 6)), true),
            record(acl(1, 1, remote.copyOfRange(5, 7)), true),
            record(acl(2, 1, other.copyOfRange(6, other.size)), true),
            record(acl(1, 1, local.copyOfRange(7, local.size))),
            record(acl(1, 1, remote.copyOfRange(7, remote.size)), true)
        ))
        assertEquals(7, result.acl)
        val (one, two) = result.connections
        assertEquals(2, one.att[5])
        assertEquals(1, two.att[5])
        assertEquals("0x0AF1", one.remote().uuids["0x0025"])
        assertEquals("0x180F", one.servers.single { !it.remote }.uuids["0x0025"])
        assertEquals("0x0AF2", two.remote().uuids["0x0025"])
        assertEquals(0, one.discarded)
        assertEquals(0, two.discarded)
    }

    @Test fun discardsOrphanOversizedReplacedAndUnfinishedFragments() {
        val complete = l2cap(findInfo(0x25, 0x0AF1))
        val prefix = complete.copyOfRange(0, 6)
        val tail = complete.copyOfRange(6, complete.size)
        val result = HciCaptureAnalyzer.analyze(capture(
            record(acl(1, 1, tail), true),
            record(acl(1, 2, prefix), true),
            record(acl(1, 1, tail + bytes(0)), true),
            record(acl(1, 2, prefix), true),
            att(1, true, findInfo(0x26, 0x0AF2), pb = 3),
            record(acl(1, 3, prefix), true),
            record(acl(1, 2, prefix), true)
        )).connections.single()
        assertEquals(5, result.discarded)
        assertEquals(mapOf(5 to 1), result.att)
        assertEquals(mapOf("0x0026" to "0x0AF2"), result.remote().uuids)
    }

    @Test fun mapsCharacteristicValueHandlesFromReadByType16IncludingFragmentedResponse() {
        val response = bytes(0x09, 7) +
            characteristic(0x20, 0x21, le16(0x0AF1)) +
            characteristic(0x22, 0x23, le16(0x0AF2)) +
            characteristic(0x24, 0x25, le16(0x0AF6)) +
            characteristic(0x26, 0x27, le16(0x0AF7))
        val pdu = l2cap(response)
        val result = HciCaptureAnalyzer.analyze(capture(
            att(1, false, readByType()),
            record(acl(1, 2, pdu.copyOfRange(0, 12)), true),
            record(acl(1, 1, pdu.copyOfRange(12, pdu.size)), true)
        )).connections.single()
        assertEquals(1, result.att[0x08])
        assertEquals(1, result.att[0x09])
        assertEquals(mapOf("0x0021" to "0x0AF1", "0x0023" to "0x0AF2",
            "0x0025" to "0x0AF6", "0x0027" to "0x0AF7"), result.remote().uuids)
        assertEquals(0, result.uncorrelatedReadByType)
    }

    @Test fun mapsReadByType128AndDoesNotTreatDeclarationHandleAsValueHandle() {
        val uuid = ByteArray(16) { it.toByte() }
        val result = HciCaptureAnalyzer.analyze(capture(
            att(1, false, readByType()),
            att(1, true, bytes(0x09, 21) + characteristic(0x28, 0x29, uuid))
        )).connections.single()
        assertEquals(mapOf("0x0029" to "0f0e0d0c0b0a09080706050403020100"), result.remote().uuids)
    }

    @Test fun doesNotGuessCharacteristicUuidFromUnrelatedOrUncorrelatedReadByType() {
        val response = bytes(0x09, 7) + characteristic(0x20, 0x21, le16(0x0AF1))
        val result = HciCaptureAnalyzer.analyze(capture(
            att(1, false, readByType()),
            att(2, true, response), // request belongs to another connection
            att(1, false, response), // response in wrong direction
            att(1, true, bytes(0x01, 0x08, 1, 0, 0x0A)), // clears pending request
            att(1, true, response),
            att(1, false, readByType(0x2901)),
            att(1, true, response),
            att(1, false, readByType()),
            att(1, true, response + bytes(0)) // malformed entry length
        ))
        assertTrue(result.connections.all { it.servers.isEmpty() })
        assertEquals(2, result.connections[0].uncorrelatedReadByType)
        assertEquals(1, result.connections[1].uncorrelatedReadByType)
    }

    @Test fun captureLossPreventsReassemblyAndDiscoveryAcrossGap() {
        val pdu = l2cap(findInfo(0x25, 0x0AF1))
        val response = bytes(0x09, 7) + characteristic(0x20, 0x21, le16(0x0AF2))
        val result = HciCaptureAnalyzer.analyze(capture(
            att(1, false, readByType()),
            record(acl(1, 2, pdu.copyOfRange(0, 6)), true),
            record(acl(1, 1, pdu.copyOfRange(6, pdu.size)), true, dropped = 1),
            record(acl(1, 2, l2cap(response)), true, dropped = 1)
        ))
        assertEquals(2, result.connectionCount)
        assertEquals(1, result.connections[0].discarded)
        assertEquals(1, result.connections[1].discarded)
        assertEquals(1, result.connections[1].uncorrelatedReadByType)
        assertTrue(result.connections.all { it.servers.isEmpty() })
    }

    @Test fun rejectsInvalidHeader() {
        try { HciCaptureAnalyzer.analyze(ByteArray(16)); fail("Deveria rejeitar") }
        catch (_: IllegalArgumentException) {}
    }
}
