package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class IdoQueryExchangeTest {
    private val normal = IdoDeviceInfo.NOTIFY
    private val bulk = IdoDeviceInfo.BULK_NOTIFY
    private val response = byteArrayOf(2, 5, 0, 0, 0, 1, 83)

    @Test fun respostaAntesDoAckNaoFinalizaPrematuramente() {
        val exchange = IdoQueryExchange(IdoQueries.Query.BATTERY, setOf(normal, bulk))
        assertNull(exchange.notification(bulk, response))
        assertEquals(83, exchange.acknowledge()!!.battery!!.percent)
        assertNull(exchange.notification(normal, response))
        assertNull(exchange.acknowledge())
    }

    @Test fun ackAntesDaRespostaFuncionaNosDoisCanais() {
        for (channel in listOf(normal, bulk)) {
            val exchange = IdoQueryExchange(IdoQueries.Query.BATTERY, setOf(normal, bulk))
            assertNull(exchange.acknowledge())
            assertNotNull(exchange.notification(channel, response))
        }
    }

    @Test fun ignoraCanalNaoHabilitadoEConsultaIncorreta() {
        val exchange = IdoQueryExchange(IdoQueries.Query.BATTERY, setOf(normal))
        assertNull(exchange.acknowledge())
        assertNull(exchange.notification(bulk, response))
        assertNull(exchange.notification(normal, byteArrayOf(2, 2, 1)))
        assertNull(exchange.notification(normal, byteArrayOf(2, 5, 1)))
        assertNotNull(exchange.notification(normal, response))
    }
}
