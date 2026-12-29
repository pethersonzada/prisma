package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class StandardGattDecoderTest {
    @Test fun decodesBatteryAndRejectsInvalidValues() {
        assertEquals("Bateria: 100%", StandardGattDecoder.decode("2a19", byteArrayOf(100)))
        assertEquals("Bateria: resposta inválida", StandardGattDecoder.decode("2a19", byteArrayOf(101)))
        assertEquals("Bateria: resposta inválida", StandardGattDecoder.decode("2a19", byteArrayOf()))
        assertEquals("Bateria: resposta inválida", StandardGattDecoder.decode("2a19", byteArrayOf(1, 2)))
    }
    @Test fun appearanceUsesLittleEndianAndExactLength() {
        assertEquals("Aparência GAP: 0x1234", StandardGattDecoder.decode("2a01", byteArrayOf(0x34, 0x12)))
        assertEquals("Aparência GAP: resposta inválida", StandardGattDecoder.decode("2a01", byteArrayOf(1)))
    }
    @Test fun removesControlsFromNamesAndDoesNotDecodeProprietaryValues() {
        assertEquals("Nome GAP: XS?1", StandardGattDecoder.decode("2a00", "XS\n1".toByteArray()))
        assertNull(StandardGattDecoder.decode("0af7", byteArrayOf(1)))
    }
    @Test fun decodesStandardDeviceInformationSafely() {
        assertEquals("Fabricante: Exemplo", StandardGattDecoder.decode("2a29", "Exemplo".toByteArray()))
        assertEquals("Modelo: XS?1", StandardGattDecoder.decode("2a24", "XS\n1".toByteArray()))
        assertEquals("Revisão de hardware: 1.0", StandardGattDecoder.decode("2a27", "1.0".toByteArray()))
        assertEquals("Revisão de firmware: 2.0", StandardGattDecoder.decode("2a26", "2.0".toByteArray()))
        assertEquals("Revisão de software: 3.1", StandardGattDecoder.decode("2a28", "3.1".toByteArray()))
        assertEquals("Fabricante: resposta inválida", StandardGattDecoder.decode("2a29", byteArrayOf()))
        assertNull(StandardGattDecoder.decode("0af7", "teste".toByteArray()))
    }
    @Test fun rejectsOversizedDeviceInformationAndLimitsDisplayedText() {
        assertEquals("Modelo: resposta inválida",
            StandardGattDecoder.decode("2a24", ByteArray(257) { 65 }))
        assertEquals("Revisão de firmware: resposta inválida",
            StandardGattDecoder.decode("2a26", byteArrayOf()))
        val decoded = StandardGattDecoder.decode("2a29", ByteArray(100) { 65 })
        assertEquals("Fabricante: " + "A".repeat(64), decoded)
    }
    @Test fun rejectsEmptyGapName() {
        assertEquals("Nome GAP: resposta inválida", StandardGattDecoder.decode("2a00", byteArrayOf()))
    }
}
