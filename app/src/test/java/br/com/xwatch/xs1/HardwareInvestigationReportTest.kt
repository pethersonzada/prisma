package br.com.xwatch.xs1

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HardwareInvestigationReportTest {
    @Test fun exportsObservedServicesAndCharacteristicsWithoutInventingChipset() {
        val report = HardwareInvestigationReport.json(
            "Serviço: 00000af0-0000-1000-8000-00805f9b34fb | Proprietário\n" +
            "  Característica: 00000af1-0000-1000-8000-00805f9b34fb | propriedades: 0x12 (read, notify)\n" +
            "    Descritor: 00002902-0000-1000-8000-00805f9b34fb",
            "0.4.0", 1234L
        )
        val json = JSONObject(report)
        assertEquals("hardware_investigation", json.getString("kind"))
        assertEquals(1, json.getJSONArray("gatt_services").length())
        assertEquals("12", json.getJSONArray("gatt_characteristics").getJSONObject(0).getString("properties_hex"))
        assertTrue(json.isNull("chipset"))
        assertTrue(json.isNull("recovery_method"))
    }

    @Test fun ignoresUnobservedIdsAndDeduplicatesServices() {
        val log = "Serviço: 0000180f-0000-1000-8000-00805f9b34fb\n" +
            "Serviço: 0000180f-0000-1000-8000-00805f9b34fb\n" +
            "Endereço: 11:22:33:44:55:66"
        val json = JSONObject(HardwareInvestigationReport.json(log, "v1", 100L))
        assertEquals(1, json.getJSONArray("gatt_services").length())
        assertEquals(0, json.getJSONArray("gatt_characteristics").length())
        assertFalse(json.getString("observed_log").contains("11:22:33:44:55:66"))
    }
}
