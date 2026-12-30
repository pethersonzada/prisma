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
        assertEquals(WatchfaceCompatibility.Status.SEM_EVIDENCIA, evidence.status)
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
    @Test fun ausenciaDeRespostaNaoAfirmaConsultaNaoRealizada() {
        val evidence = WatchfaceCompatibility.Evidence(null, null, null)
        assertTrue(evidence.summary().contains("funcionalidades: sem resposta disponível"))
        assertTrue(evidence.summary().contains("funcionalidades estendidas: sem resposta disponível"))
        assertFalse(evidence.canTransfer)
    }

    @Test fun respostaParcialPreservaAusenciaDeOutraResposta() {
        val evidence = WatchfaceCompatibility.Evidence(null, "02 02 01", null)
        assertTrue(evidence.summary().contains("funcionalidades: 02 02 01"))
        assertTrue(evidence.summary().contains("funcionalidades estendidas: sem resposta disponível"))
        assertFalse(evidence.canTransfer)
    }

    @Test fun handshakeSemPerfilValidadoNaoLiberaTransferencia() {
        val evidence = WatchfaceCompatibility.Evidence(null, "02 02 FF", "02 07 FF", true, false)
        assertEquals(WatchfaceCompatibility.Status.CAPACIDADES_SEM_IDENTIFICACAO, evidence.status)
        assertFalse(evidence.canTransfer)
        assertTrue(evidence.summary().contains("transferência IWF bloqueada"))
    }

    @Test fun homologacaoPendenteExigeIdentificacaoDoDispositivo() {
        val device = IdoDeviceInfo.Info(0x1EB0, 1, 1, 0, 83)
        val evidence = WatchfaceCompatibility.Evidence(device, null, null, true, true)
        assertEquals(WatchfaceCompatibility.Status.AGUARDANDO_HOMOLOGACAO, evidence.status)
        assertFalse(evidence.canTransfer)
    }

    @Test fun matrizDeEvidenciasNaoAutorizaTransferencia() {
        val device = IdoDeviceInfo.Info(0x1EB0, 1, 1, 0, 83)
        for (identified in listOf(false, true)) {
            for (handshake in listOf(false, true)) {
                for (profile in listOf(false, true)) {
                    val evidence = WatchfaceCompatibility.Evidence(
                        if (identified) device else null,
                        "02 02 FF", "02 07 FF", handshake, profile
                    )
                    val expected = when {
                        identified && handshake && profile -> WatchfaceCompatibility.Status.AGUARDANDO_HOMOLOGACAO
                        identified -> WatchfaceCompatibility.Status.IDENTIFICADO_SEM_PROTOCOLO
                        else -> WatchfaceCompatibility.Status.CAPACIDADES_SEM_IDENTIFICACAO
                    }
                    assertEquals("Identificado=$identified handshake=$handshake perfil=$profile", expected, evidence.status)
                    assertFalse("Transferência bloqueada em todas as combinações", evidence.canTransfer)
                }
            }
        }
    }

    @Test fun resumoExplicitaVerificacoesSemPrometerTransferencia() {
        val device = IdoDeviceInfo.Info(0x1EB0, 1, 1, 0, 83)
        val incomplete = WatchfaceCompatibility.Evidence(device, null, null, true, false)
        assertTrue(incomplete.summary().contains("handshake de transferência verificado: sim"))
        assertTrue(incomplete.summary().contains("perfil de destino verificado: não"))
        assertFalse(incomplete.canTransfer)

        val pending = WatchfaceCompatibility.Evidence(device, null, null, true, true)
        assertTrue(pending.summary().contains("perfil de destino verificado: sim"))
        assertTrue(pending.summary().contains("transferência IWF bloqueada"))
        assertFalse(pending.canTransfer)
    }

    @Test fun respostasVaziasNaoSaoTratadasComoEvidencia() {
        val evidence = WatchfaceCompatibility.Evidence(null, "", "   ")
        assertEquals(WatchfaceCompatibility.Status.SEM_EVIDENCIA, evidence.status)
        assertTrue(evidence.summary().contains("funcionalidades: sem resposta disponível"))
        assertTrue(evidence.summary().contains("funcionalidades estendidas: sem resposta disponível"))
        assertFalse(evidence.canTransfer)
    }

    @Test fun resumoLimitaBytesExibidosSemAlterarEvidencia() {
        val features = "AA".repeat(200)
        val extended = "BB".repeat(200)
        val evidence = WatchfaceCompatibility.Evidence(null, features, extended)
        assertEquals(WatchfaceCompatibility.Status.CAPACIDADES_SEM_IDENTIFICACAO, evidence.status)
        assertTrue(evidence.summary().contains("funcionalidades: " + "AA".repeat(80)))
        assertTrue(evidence.summary().contains("funcionalidades estendidas: " + "BB".repeat(80)))
        assertFalse(evidence.summary().contains("AA".repeat(81)))
        assertFalse(evidence.summary().contains("BB".repeat(81)))
        assertEquals(features, evidence.featuresHex)
        assertEquals(extended, evidence.extendedFeaturesHex)
        assertFalse(evidence.canTransfer)
    }

}
