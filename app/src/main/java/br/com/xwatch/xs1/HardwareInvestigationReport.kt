package br.com.xwatch.xs1

import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports observed GATT evidence without guessing the chipset, bootloader or firmware.
 * The input is the locally sanitized diagnostic log. No BLE writes or network requests.
 */
object HardwareInvestigationReport {
    private val uuid = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val property = Regex("propriedades: 0x([0-9a-fA-F]+)")

    fun json(log: String, appVersion: String, capturedAt: Long): String {
        require(capturedAt > 0)
        val safe = BleReportSanitizer.sanitize(log).take(200_000)
        val services = sortedSetOf<String>()
        val characteristics = sortedMapOf<String, String>()
        val descriptors = sortedSetOf<String>()
        safe.lineSequence().forEach { line ->
            val id = uuid.find(line)?.value?.lowercase() ?: return@forEach
            when {
                line.trimStart().startsWith("Serviço: ") -> services.add(id)
                line.trimStart().startsWith("Característica: ") -> {
                    characteristics[id] = property.find(line)?.groupValues?.get(1)?.lowercase() ?: "desconhecidas"
                }
                line.trimStart().startsWith("Descritor: ") -> descriptors.add(id)
            }
        }
        val json = JSONObject()
            .put("schema", 1)
            .put("kind", "hardware_investigation")
            .put("captured_at_ms", capturedAt)
            .put("app_version", appVersion.take(64))
            .put("gatt_services", JSONArray(services.toList()))
            .put("gatt_characteristics", JSONArray(characteristics.map { (id, props) ->
                JSONObject().put("uuid", id).put("properties_hex", props)
            }))
            .put("gatt_descriptors", JSONArray(descriptors.toList()))
            .put("observed_log", safe)
            .put("chipset", JSONObject.NULL)
            .put("bootloader", JSONObject.NULL)
            .put("flash_layout", JSONObject.NULL)
            .put("recovery_method", JSONObject.NULL)
            .put("limitations", JSONArray(listOf(
                "UUIDs GATT nao identificam com seguranca o chipset ou bootloader.",
                "O aplicativo nao tem acesso ao log HCI de outros aplicativos.",
                "Nenhuma escrita BLE, DFU ou leitura de memoria flash foi executada."
            )))
        return json.toString(2)
    }
}
