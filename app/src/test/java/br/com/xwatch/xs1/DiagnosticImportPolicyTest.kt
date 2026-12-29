package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class DiagnosticImportPolicyTest {
    private val now = 1_800_000_000_000L

    @Test fun acceptsValidExportFields() {
        assertTrue(DiagnosticImportPolicy.valid(now, "0.4.0-beta.1", "Serviço: 0000180f-0000-1000-8000-00805f9b34fb | Battery", now))
        assertTrue(DiagnosticImportPolicy.valid(now, "", "Linha 1\nLinha 2\tOK", now))
        assertTrue(DiagnosticImportPolicy.valid(now + 86_400_000L, "v1", "report", now))
    }

    @Test fun rejectsMissingAndFutureDates() {
        assertFalse(DiagnosticImportPolicy.valid(0, "v1", "report", now))
        assertFalse(DiagnosticImportPolicy.valid(now + 86_400_001L, "v1", "report", now))
        assertFalse(DiagnosticImportPolicy.valid(Long.MAX_VALUE, "v1", "report", Long.MAX_VALUE))
        assertFalse(DiagnosticImportPolicy.valid(1, "v1", "report", 0))
    }

    @Test fun rejectsOversizedOrBlankFields() {
        assertFalse(DiagnosticImportPolicy.valid(now, "x".repeat(65), "report", now))
        assertFalse(DiagnosticImportPolicy.valid(now, "v1", " ".repeat(4), now))
        assertFalse(DiagnosticImportPolicy.valid(now, "v1", "x".repeat(200_001), now))
        assertTrue(DiagnosticImportPolicy.valid(now, "v1", "x".repeat(200_000), now))
    }

    @Test fun rejectsControlCharactersInImportedData() {
        assertFalse(DiagnosticImportPolicy.valid(now, "v1\u0000", "report", now))
        assertFalse(DiagnosticImportPolicy.valid(now, "v1", "report\u0000hidden", now))
        assertFalse(DiagnosticImportPolicy.valid(now, "v1", "report\u0007", now))
    }
}
