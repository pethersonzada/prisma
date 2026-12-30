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
}
