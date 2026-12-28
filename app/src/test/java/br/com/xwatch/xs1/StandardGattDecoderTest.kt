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
    @Test fun rejectsEmptyGapName() {
        assertEquals("Nome GAP: resposta inválida", StandardGattDecoder.decode("2a00", byteArrayOf()))
    }
}
