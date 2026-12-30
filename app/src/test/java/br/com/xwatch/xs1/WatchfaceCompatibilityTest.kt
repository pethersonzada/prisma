package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class WatchfaceCompatibilityTest {
    @Test fun identificacaoNaoLiberaTransferencia() {
        val device = IdoDeviceInfo.Info(0x1EB0, 1, 1, 0, 83)
        val evidence = WatchfaceCompatibility.Evidence(device, "02 02 FF FF", "02 07 01")
        assertEquals(WatchfaceCompatibility.Status.IDENTIFICADO_SEM_PROTOCOLO, evidence.status)
        assertFalse(evidence.canTransfer)
        assertTrue(evidence.summary().contains("0x1EB0"))
    }

    @Test fun nemHandshakeDeclaradoLiberaGravacaoSemHomologacao() {
        val evidence = WatchfaceCompatibility.Evidence(null, null, null, true, true)
        assertEquals(WatchfaceCompatibility.Status.AGUARDANDO_HOMOLOGACAO, evidence.status)
        assertFalse(evidence.canTransfer)
    }

    @Test fun respostasDeCapacidadesSemIdentificacaoSaoEvidenciaParcial() {
        val evidence = WatchfaceCompatibility.Evidence(null, "02 02 01", null)
        assertEquals(WatchfaceCompatibility.Status.CAPACIDADES_SEM_IDENTIFICACAO, evidence.status)
        assertFalse(evidence.canTransfer)
        assertTrue(evidence.summary().contains("CAPACIDADES_SEM_IDENTIFICACAO"))
        val extendedOnly = WatchfaceCompatibility.Evidence(null, null, "02 07 01")
        assertEquals(WatchfaceCompatibility.Status.CAPACIDADES_SEM_IDENTIFICACAO, extendedOnly.status)
        assertFalse(extendedOnly.canTransfer)
    }

    @Test fun semEvidenciaNaoInferePerfilIdw13() {
        val evidence = WatchfaceCompatibility.Evidence(null, null, null)
        assertEquals(WatchfaceCompatibility.Status.SEM_EVIDENCIA, evidence.status)
        assertFalse(evidence.summary().contains("IDW13"))
    }
}
