package br.com.xwatch.xs1

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test
import br.com.xwatch.xs1.IdoEntryProtocol.Command

class IdoEntryProtocolTest {
    private fun ack(command: Command) = ByteArray(20).apply {
        this[0] = command.group.toByte()
        this[1] = command.key.toByte()
    }

    @Test fun bindEUnbindTemChavesDistintas() {
        assertArrayEquals(byteArrayOf(4, 1, 0xF1.toByte(), 1, 1, 2, 2, 1, 0),
            IdoEntryProtocol.request(Command.BIND))
        assertArrayEquals(byteArrayOf(4, 2, 0xF1.toByte(), 1, 1, 2, 2, 1, 0),
            IdoEntryProtocol.request(Command.UNBIND))
    }

    @Test fun horaNoFormatoCapturado() {
        val time = ZonedDateTime.of(2026, 3, 19, 12, 7, 42, 0, ZoneId.of("America/Recife"))
        assertArrayEquals(byteArrayOf(3, 1, 0xEA.toByte(), 7, 3, 19, 12, 7, 42, 3, 0, 0, 0, 0, 0, 0),
            IdoEntryProtocol.request(Command.SET_TIME, time))
    }

    @Test fun horaLocalEDataRespeitamFusoEDomingo() {
        val instant = Instant.parse("2026-03-09T01:00:00Z")
        val time = instant.atZone(ZoneId.of("America/Recife"))
        val packet = IdoEntryProtocol.request(Command.SET_TIME, time)
        assertEquals(8, packet[5].toInt())
        assertEquals(22, packet[6].toInt())
        assertEquals(6, packet[9].toInt())
        assertTrue(packet.drop(10).all { it == 0.toByte() })
        val utc = IdoEntryProtocol.request(Command.SET_TIME, instant.atZone(ZoneId.of("UTC")))
        assertEquals(9, utc[5].toInt())
        assertEquals(1, utc[6].toInt())
    }

    @Test fun rejeitaRespostaDeOutroComandoETruncamento() {
        assertNull(IdoEntryProtocol.parse(Command.BIND, ack(Command.SET_TIME)))
        assertNull(IdoEntryProtocol.parse(Command.BIND, byteArrayOf(4, 1)))
        assertFalse(IdoEntryProtocol.parse(Command.BIND, byteArrayOf(4, 1, 0))!!.matchesObservedAck)
        val unknown = ack(Command.BIND).apply { this[2] = 1 }
        assertEquals(1, IdoEntryProtocol.parse(Command.BIND, unknown)!!.status)
        assertFalse(IdoEntryProtocol.parse(Command.BIND, unknown)!!.matchesObservedAck)
        val extra = ack(Command.BIND).apply { this[5] = 1 }
        assertFalse(IdoEntryProtocol.parse(Command.BIND, extra)!!.matchesObservedAck)
        assertTrue(IdoEntryProtocol.parse(Command.BIND, ack(Command.BIND))!!.matchesObservedAck)
    }

    @Test fun esperaAckAttERespostaEmQualquerOrdem() {
        for (channel in listOf(IdoDeviceInfo.NOTIFY, IdoDeviceInfo.BULK_NOTIFY)) {
            val first = IdoEntryExchange(Command.BIND, setOf(channel))
            assertNull(first.notification(channel, ack(Command.BIND)))
            assertTrue(first.acknowledge()!!.matchesObservedAck)
            assertNull(first.acknowledge())
            assertNull(first.notification(channel, ack(Command.BIND)))
            val second = IdoEntryExchange(Command.BIND, setOf(channel))
            assertNull(second.acknowledge())
            assertNull(second.notification("outro canal", ack(Command.BIND)))
            assertNull(second.notification(channel, ack(Command.SET_TIME)))
            assertTrue(second.notification(channel, ack(Command.BIND))!!.matchesObservedAck)
        }
    }

    @Test fun setTimeExigeBindEAConfirmacaoVisual() {
        val session = IdoEntrySession()
        assertFalse(session.canStart(Command.SET_TIME))
        assertFalse(session.confirmScreen())
        assertFalse(session.canStart(Command.UNBIND))
        assertTrue(session.start(Command.BIND))
        assertFalse(session.start(Command.BIND))
        session.record(IdoEntryProtocol.parse(Command.BIND, ack(Command.BIND))!!)
        assertFalse(session.canStart(Command.SET_TIME))
        assertTrue(session.confirmScreen())
        assertTrue(session.start(Command.SET_TIME))
        assertFalse(session.start(Command.SET_TIME))
        session.record(IdoEntryProtocol.parse(Command.SET_TIME, ack(Command.SET_TIME))!!)
        assertTrue(session.timeAck)
        assertTrue(session.start(Command.UNBIND))
        session.record(IdoEntryProtocol.parse(Command.UNBIND, ack(Command.UNBIND))!!)
        assertFalse(session.timeAck)
        assertFalse(session.canStart(Command.SET_TIME))
        assertFalse(IdoEntrySession().canStart(Command.SET_TIME))
    }

    @Test fun statusDesconhecidoNaoLiberaHorario() {
        val session = IdoEntrySession()
        assertTrue(session.start(Command.BIND))
        session.record(IdoEntryProtocol.parse(Command.BIND, ack(Command.BIND).apply { this[2] = 5 })!!)
        assertEquals(IdoEntrySession.Binding.UNCERTAIN, session.binding)
        assertFalse(session.confirmScreen())
        assertFalse(session.canStart(Command.SET_TIME))
    }
}
