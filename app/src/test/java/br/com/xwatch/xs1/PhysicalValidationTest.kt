package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class PhysicalValidationTest {
    @Test fun allItemsAppearAndDefaultToPending() {
        val rows=PhysicalValidation.complete(emptyList())
        assertEquals(11,rows.size)
        assertEquals(11,rows.map{it.item}.distinct().size)
        assertTrue(rows.all{it.status==PhysicalValidation.Status.PENDING})
    }
    @Test fun resultsRemainIndependentAndNotesAreNeverExported() {
        val entry=PhysicalValidation.Entry(PhysicalValidation.Item.V3_HR,PhysicalValidation.Status.FAILED,
            PhysicalValidation.Observation.PARSE,"Miguel token=secret 00:11:22:33:44:55")
        val json=BleReportSanitizer.validationJson(listOf(entry))
        assertEquals(11,json.length())
        val row=(0 until json.length()).map{json.getJSONObject(it)}.first{it.getString("item")=="V3_HR"}
        assertEquals("Falhou",row.getString("status"))
        assertTrue(row.getBoolean("local_note_omitted"))
        val markdown=BleReportSanitizer.validationMarkdown(listOf(entry))
        for(value in listOf(json.toString(),markdown)){
            assertFalse(value.contains("Miguel"));assertFalse(value.contains("secret"));assertFalse(value.contains("00:11"))
            assertTrue(value.contains("CRC / sequência / formato incompatível"))
        }
        assertEquals(PhysicalValidation.Status.PENDING,PhysicalValidation.complete(listOf(entry)).first{it.item==PhysicalValidation.Item.V3_SPO2}.status)
    }
    @Test fun localNoteIsBoundedAndSingleLine(){
        val note=PhysicalValidation.note(" Teste\n"+"a".repeat(150))
        assertEquals(120,note.length);assertFalse(note.contains("\n"))
    }
}
