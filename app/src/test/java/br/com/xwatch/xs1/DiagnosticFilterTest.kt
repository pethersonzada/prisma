package br.com.xwatch.xs1
import org.junit.Assert.*
import org.junit.Test
class DiagnosticFilterTest {
    @Test fun filtersOnlyMatchingChannelDirectionAndOpcode(){
        val event="Controle TX 0AF6: 33 DA AD DA AD 01 88 00 05 00 02 00"
        assertTrue(DiagnosticFilter.matches(event,"TX","0AF6","05"))
        assertFalse(DiagnosticFilter.matches(event,"RX","0AF6","05"))
        assertFalse(DiagnosticFilter.matches(event,"TX","0AF2","05"))
        assertFalse(DiagnosticFilter.matches(event,"TX","0AF6","04"))
        assertTrue(DiagnosticFilter.matches("Config RX 0AFF: 03 28","RX","Outros","03"))
    }
    @Test fun redactsPersonalPayloadAndActivity(){
        val safe=BleReportSanitizer.sanitize("IDO RX 0AF7: 02 A0 12 34 | 2026-12-29\nIDO GET 02 A0: 1234 passos, 100 m")
        assertFalse(safe.contains("12 34"))
        assertFalse(safe.contains("1234 passos"))
    }
}
