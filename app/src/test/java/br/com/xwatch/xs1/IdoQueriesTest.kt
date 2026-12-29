package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class IdoQueriesTest {
    @Test fun consultasLimitadasAoGrupoInformativo() {
        assertEquals(4, IdoQueries.Query.values().size)
        assertArrayEquals(byteArrayOf(2, 1), IdoQueries.request(IdoQueries.Query.DEVICE_INFO))
        assertArrayEquals(byteArrayOf(2, 2), IdoQueries.request(IdoQueries.Query.FEATURES))
        assertArrayEquals(byteArrayOf(2, 5), IdoQueries.request(IdoQueries.Query.BATTERY))
        assertArrayEquals(byteArrayOf(2, 7), IdoQueries.request(IdoQueries.Query.EXTENDED_FEATURES))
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
}
