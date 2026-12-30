package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class IdoEvidenceComparisonTest {
    private fun bytes(hex: String): ByteArray =
        hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun respostaFisicaRepetidaSemDiferencas() {
        val observed = bytes("02 02 FB 0A FF 43 3F 6F 89 15 3F 0A 88 00 02 80 51 EF 64 02")
        val result = IdoEvidenceComparison.compare(IdoQueries.Query.FEATURES, observed, observed.copyOf())
        assertNotNull(result)
        assertTrue(result!!.identical)
        assertTrue(result.differences.isEmpty())
    }

    @Test fun identificaOffsetDeDiferencaSemInterpretarBits() {
        val first = bytes("02 07 00 04 40 FF 38 4C B5 3F 0B 19 00 E2 95 CF 57 01 00 14")
        val second = first.copyOf().also { it[4] = 0x41; it[19] = 0x15 }
        val result = IdoEvidenceComparison.compare(IdoQueries.Query.EXTENDED_FEATURES, first, second)!!
        assertFalse(result.identical)
        assertEquals(listOf(4, 19), result.differences.map { it.offset })
        assertEquals(0x40, result.differences[0].first)
        assertEquals(0x41, result.differences[0].second)
    }

    @Test fun tamanhoDiferenteERepresentadoComoByteAusente() {
        val first = bytes("02 02 01 02")
        val second = bytes("02 02 01")
        val result = IdoEvidenceComparison.compare(IdoQueries.Query.FEATURES, first, second)!!
        assertEquals(listOf(IdoEvidenceComparison.Difference(3, 2, null)), result.differences)
    }

    @Test fun resumoMostraOffsetsHexadecimaisSemInterpretacao() {
        val first = bytes("02 07 00 04 40")
        val second = bytes("02 07 00 04 41 10")
        val result = IdoEvidenceComparison.compare(IdoQueries.Query.EXTENDED_FEATURES, first, second)!!
        assertEquals("Diferenças em 2 posição(ões): offset 4: 0x40 -> 0x41; offset 5: ausente -> 0x10",
            result.summary())
        assertEquals("Payloads idênticos",
            IdoEvidenceComparison.compare(IdoQueries.Query.EXTENDED_FEATURES, first, first)!!.summary())
    }

    @Test fun rejeitaComandosOuPacotesIncompativeis() {
        val features = bytes("02 02 FB 0A")
        val extended = bytes("02 07 00 04")
        assertNull(IdoEvidenceComparison.compare(IdoQueries.Query.FEATURES, features, extended))
        assertNull(IdoEvidenceComparison.compare(IdoQueries.Query.DEVICE_INFO, features, features))
        assertNull(IdoEvidenceComparison.compare(IdoQueries.Query.FEATURES, features, byteArrayOf(2, 2)))
    }
}
