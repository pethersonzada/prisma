package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class IdoQueriesTest {
    @Test fun consultasLimitadasAoGrupoInformativo() {
        assertEquals(5, IdoQueries.Query.values().size)
        assertArrayEquals(byteArrayOf(2, 1), IdoQueries.request(IdoQueries.Query.DEVICE_INFO))
        assertArrayEquals(byteArrayOf(2, 2), IdoQueries.request(IdoQueries.Query.FEATURES))
        assertArrayEquals(byteArrayOf(2, 5), IdoQueries.request(IdoQueries.Query.BATTERY))
        assertArrayEquals(byteArrayOf(2, 7), IdoQueries.request(IdoQueries.Query.EXTENDED_FEATURES))
        assertArrayEquals(byteArrayOf(2, 0xA0.toByte()), IdoQueries.request(IdoQueries.Query.LIVE_DATA))
    }

    @Test fun registraBytesSemInterpretarFuncionalidades() {
        val result = IdoQueries.parse(IdoQueries.Query.FEATURES, byteArrayOf(2, 2, 0xFF.toByte(), 0))
        assertNotNull(result)
        assertEquals("02 02 FF 00", result!!.rawHex)
        assertNull(result.deviceInfo)
    }

    @Test fun rejeitaPacotesIncompatíveis() {
        assertNull(IdoQueries.parse(IdoQueries.Query.FEATURES, byteArrayOf(2)))
        assertNull(IdoQueries.parse(IdoQueries.Query.FEATURES, byteArrayOf(2, 2)))
        assertNull(IdoQueries.parse(IdoQueries.Query.BATTERY, byteArrayOf(2, 5)))
        assertNull(IdoQueries.parse(IdoQueries.Query.EXTENDED_FEATURES, byteArrayOf(2, 7)))
        assertNull(IdoQueries.parse(IdoQueries.Query.FEATURES, byteArrayOf(2, 5, 0)))
        assertNull(IdoQueries.parse(IdoQueries.Query.FEATURES, byteArrayOf(3, 2, 0)))
        assertNull(IdoQueries.parse(IdoQueries.Query.FEATURES, ByteArray(513) { 2 }))
    }

    @Test fun naoAceitaIdentificacaoSemPayloadCompleto() {
        assertNull(IdoQueries.parse(IdoQueries.Query.DEVICE_INFO, byteArrayOf(2, 1)))
        assertNull(IdoQueries.parse(IdoQueries.Query.DEVICE_INFO, byteArrayOf(2, 1, 0, 0, 0, 0, 0, 0xFF.toByte())))
    }

    @Test fun reaproveitaDecodificadorValidadoDaIdentificacao() {
        val result = IdoQueries.parse(IdoQueries.Query.DEVICE_INFO, byteArrayOf(2, 1, 0x14, 2, 17, 0, 2, 83))
        assertEquals(0x0214, result!!.deviceInfo!!.deviceId)
        assertEquals(83, result.deviceInfo!!.batteryPercent)
    }

    @Test fun bateriaDetalhadaValida() {
        val battery = IdoQueries.parse(IdoQueries.Query.BATTERY,
            byteArrayOf(2, 5, 0, 0x84.toByte(), 0x0E, 1, 83))!!.battery!!
        assertEquals(3716, battery.millivolts)
        assertEquals(83, battery.percent)
        assertEquals("carregando", battery.stateLabel)
    }

    @Test fun bateriaTruncadaOuPercentualInvalido() {
        assertNull(IdoQueries.parse(IdoQueries.Query.BATTERY, byteArrayOf(2, 5, 0, 0, 0, 0)))
        assertNull(IdoQueries.parse(IdoQueries.Query.BATTERY, byteArrayOf(2, 5, 0, 0, 0, 0, 101)))
        val battery = IdoQueries.parse(IdoQueries.Query.BATTERY,
            byteArrayOf(2, 5, 0, 0, 0, 9, 0))!!.battery!!
        assertNull(battery.millivolts)
        assertEquals("estado desconhecido (9)", battery.stateLabel)
    }

    @Test fun atividadeUsaInteirosSemSinalEUltimaMedicao() {
        val packet = byteArrayOf(2, 0xA0.toByte(), -1, -1, -1, -1,
            4, 0, 0, 0, 0x34, 0x12, 0, 0, 2, 0, 0, 0, 75)
        val live = IdoQueries.parse(IdoQueries.Query.LIVE_DATA, packet)!!.liveData!!
        assertEquals(4294967295L, live.steps)
        assertEquals(4L, live.recordedMinutes)
        assertEquals(4660L, live.meters)
        assertEquals(2L, live.goals)
        assertEquals(75, live.lastHeartRate)
        packet[18] = -1
        assertNull(IdoQueries.parse(IdoQueries.Query.LIVE_DATA, packet)!!.liveData!!.lastHeartRate)
        assertNull(IdoQueries.parse(IdoQueries.Query.LIVE_DATA, packet.copyOf(18)))
    }
}
