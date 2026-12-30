package br.com.xwatch.xs1

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchfaceQueryStatusTest {
    @Test fun cobreTodasAsCombinacoesDeEstado() {
        for (received in listOf(false, true)) {
            for (timeout in listOf(false, true)) {
                for (started in listOf(false, true)) {
                    val expected = when {
                        received -> "resposta recebida"
                        timeout -> "timeout"
                        started -> "solicitada sem resposta"
                        else -> "não iniciada"
                    }
                    assertEquals(expected, WatchfaceQueryStatus.label(received, timeout, started))
                }
            }
        }
    }
    @Test fun distingueConsultaAtivaDeConsultaSemResposta() {
        assertEquals("em andamento", WatchfaceQueryStatus.label(false, false, true, true))
        assertEquals("solicitada sem resposta", WatchfaceQueryStatus.label(false, false, true, false))
        assertEquals("não iniciada", WatchfaceQueryStatus.label(false, false, false, true))
        assertEquals("timeout", WatchfaceQueryStatus.label(false, true, true, true))
        assertEquals("resposta recebida", WatchfaceQueryStatus.label(true, true, true, true))
    }

    @Test fun cicloConsultaTimeoutDesconexaoReconexaoNaoReaproveitaEstadoAntigo() {
        val initial = WatchfaceQueryStatus.Snapshot()
        assertEquals("não iniciada", initial.label())
        val started = initial.start()
        assertEquals("em andamento", started.label())
        val failed = started.timeout()
        assertEquals("timeout", failed.label())
        org.junit.Assert.assertTrue(failed.historicalTimeout)
        val reconnected = failed.reconnect()
        assertEquals("não iniciada", reconnected.label())
        org.junit.Assert.assertTrue(reconnected.historicalTimeout)
        assertEquals("em andamento", reconnected.start().label())
        assertEquals("resposta recebida", reconnected.start().receive().label())
    }

    @Test fun respostaAntesDeTimeoutNaoCriaFalhaHistorica() {
        val success = WatchfaceQueryStatus.Snapshot().start().receive()
        assertEquals("resposta recebida", success.label())
        org.junit.Assert.assertFalse(success.historicalTimeout)
        assertEquals("não iniciada", success.reconnect().label())
    }

    @Test fun estadoObservadoPeloBleUsaMesmaClassificacaoDoCiclo() {
        val active = WatchfaceQueryStatus.Snapshot.observed(false, false, true, true)
        assertEquals("em andamento", active.label())
        val received = WatchfaceQueryStatus.Snapshot.observed(true, false, true, false)
        assertEquals("resposta recebida", received.label())
        val reset = WatchfaceQueryStatus.Snapshot.observed(false, false, false, false)
        assertEquals("não iniciada", reset.label())
        val timeout = WatchfaceQueryStatus.Snapshot.observed(false, true, true, false)
        assertEquals("timeout", timeout.label())
    }

    @Test fun novaTentativaNaoDeveHerdarRespostaDaConsultaAnterior() {
        val oldResponse = WatchfaceQueryStatus.Snapshot.observed(true, false, true, false)
        assertEquals("resposta recebida", oldResponse.label())
        val retry = WatchfaceQueryStatus.Snapshot().start()
        assertEquals("em andamento", retry.label())
        assertEquals("solicitada sem resposta", retry.copy(active = false).label())
    }

    @Test fun reiniciarConsultaLimpaRespostaETimeoutDaTentativaAnterior() {
        val afterReply = WatchfaceQueryStatus.Snapshot().start().receive()
        assertEquals("resposta recebida", afterReply.label())
        val retry = afterReply.start()
        assertEquals("em andamento", retry.label())
        org.junit.Assert.assertFalse(retry.responseReceived)
        val afterTimeout = retry.timeout()
        assertEquals("timeout", afterTimeout.label())
        val retryAfterTimeout = afterTimeout.start()
        assertEquals("em andamento", retryAfterTimeout.label())
        org.junit.Assert.assertFalse(retryAfterTimeout.timedOut)
        org.junit.Assert.assertTrue(retryAfterTimeout.historicalTimeout)
    }

}
