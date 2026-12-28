package br.com.xwatch.xs1

import org.junit.Assert.assertEquals
import org.junit.Test

class GattPropertyFormatterTest {
    @Test fun formatsReadAndNotify() {
        assertEquals("READ, NOTIFY", GattPropertyFormatter.describe(0x12))
    }

    @Test fun formatsWriteModesSeparately() {
        assertEquals("WRITE_NO_RESPONSE, WRITE", GattPropertyFormatter.describe(0x0c))
    }

    @Test fun handlesUnknownFlags() {
        assertEquals("Nenhuma propriedade reconhecida", GattPropertyFormatter.describe(0))
    }
    @Test fun preservesUnknownBitsInDiagnosticDescription() {
        assertEquals("READ, bits desconhecidos: 0x100", GattPropertyFormatter.describe(0x102))
    }
}
