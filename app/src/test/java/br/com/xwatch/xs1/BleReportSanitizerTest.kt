package br.com.xwatch.xs1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BleReportSanitizerTest {
    @Test fun qrSummaryDoesNotExposeOpaqueContents() {
        val payloads = listOf("AABBCCDDEEFF", "https://example.org/?token=private", "Nome de teste", "AA:BB:CC:DD:EE:FF")
        payloads.forEach {
            assertEquals("QR Code lido. Conteúdo ocultado por privacidade.", BleReportSanitizer.sanitizeQrContent(it))
        }
        assertEquals("QR Code sem conteúdo de texto.", BleReportSanitizer.sanitizeQrContent(" "))
    }

    @Test fun hidesBluetoothAddress() {
        val result = BleReportSanitizer.sanitize("Relógio AA:bb:01:2F:9c:00 RSSI -42")
        assertFalse(result.contains("AA:bb:01:2F:9c:00"))
        assertTrue(result.contains("[ENDEREÇO BLE OCULTO]"))
        assertTrue(result.contains("RSSI -42"))
    }

    @Test fun keepsGattUuidsIntact() {
        val uuid = "0000180a-0000-1000-8000-00805f9b34fb"
        assertEquals("Serviço: " + uuid, BleReportSanitizer.sanitize("Serviço: " + uuid))
    }

    @Test fun hidesNamesFromScanAndGap() {
        val report = "Encontrado: Relógio | de Miguel | AA:BB:CC:DD:EE:FF | RSSI -42\nNome GAP: Miguel"
        val result = BleReportSanitizer.sanitize(report)
        assertFalse(result.contains("Miguel"))
        assertTrue(result.contains("Encontrado: [NOME OCULTO] |"))
        assertTrue(result.contains("Nome GAP: [NOME OCULTO]"))
        assertTrue(result.contains("RSSI -42"))
    }

    @Test fun hidesMoreThanOneAddress() {
        val result = BleReportSanitizer.sanitize("00:11:22:33:44:55 e AA:BB:CC:DD:EE:FF")
        assertEquals("[ENDEREÇO BLE OCULTO] e [ENDEREÇO BLE OCULTO]", result)
    }
    @Test fun hidesScanNameWithTimestamp() {
        val source = "Encontrado: Relógio de Ana | AA:BB:CC:DD:EE:FF | RSSI -51 | 2026-12-28 12:30:00"
        val result = BleReportSanitizer.sanitize(source)
        assertFalse(result.contains("Ana"))
        assertFalse(result.contains("AA:BB"))
        assertTrue(result.contains("RSSI -51 | 2026-12-28 12:30:00"))
    }

    @Test fun hidesGapNameWithoutLosingTimestamp() {
        val result = BleReportSanitizer.sanitize("Nome GAP: Ana XS-1 | 2026-12-28 12:30:00")
        assertEquals("Nome GAP: [NOME OCULTO] | 2026-12-28 12:30:00", result)
    }

    @Test fun hidesMultipleGapNamesWithoutCrossingLines() {
        val report = "Nome GAP: Ana | 2026-12-28 12:30:00\nServiço: 1800\nNome GAP: João"
        assertEquals("Nome GAP: [NOME OCULTO] | 2026-12-28 12:30:00\nServiço: 1800\nNome GAP: [NOME OCULTO]", BleReportSanitizer.sanitize(report))
    }
}
