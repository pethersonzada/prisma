package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class DiagnosticHistoryOrderTest {
    @Test fun oldImportedSessionDoesNotEvictRecentSessions() {
        val entries = listOf(100L, 90L, 80L, 10L)
        assertEquals(listOf(100L, 90L, 80L), DiagnosticHistoryOrder.newestFirst(entries, 3) { it })
    }

    @Test fun unorderedLegacyHistoryIsSortedBeforeRetention() {
        val entries = listOf(10L, 100L, 40L, 80L)
        assertEquals(listOf(100L, 80L), DiagnosticHistoryOrder.newestFirst(entries, 2) { it })
    }

    @Test fun equalTimestampsRetainInputOrder() {
        val entries = listOf("A" to 20L, "B" to 20L, "C" to 10L)
        assertEquals(listOf("A", "B"), DiagnosticHistoryOrder.newestFirst(entries, 2) { it.second }.map { it.first })
    }

    @Test fun rejectsInvalidRetention() {
        try {
            DiagnosticHistoryOrder.newestFirst(listOf(1L), 0) { it }
            fail("Limite zero deve ser recusado")
        } catch (_: IllegalArgumentException) { }
    }
}
