package br.com.xwatch.xs1

import java.util.Locale
import java.util.UUID

/**
 * Classifica apenas UUIDs padronizados do Bluetooth SIG.
 * UUID desconhecido não indica chipset, bootloader ou suporte a DFU.
 */
object GattServiceClassifier {
    private val knownServices = mapOf(
        0x1800 to "Generic Access",
        0x1801 to "Generic Attribute",
        0x180A to "Device Information",
        0x180F to "Battery Service",
        0x180D to "Heart Rate",
        0x1809 to "Health Thermometer",
        0x1810 to "Blood Pressure",
        0x1816 to "Cycling Speed and Cadence",
        0x181A to "Environmental Sensing"
    )

    fun isKnownStandard(uuid: UUID): Boolean {
        val normalized = uuid.toString().lowercase(Locale.ROOT)
        val assigned = Regex("^0000([0-9a-f]{4})-0000-1000-8000-00805f9b34fb$")
            .matchEntire(normalized)?.groupValues?.get(1)?.toIntOrNull(16)
        return assigned != null && knownServices.containsKey(assigned)
    }

    fun describe(uuid: UUID): String {
        val normalized = uuid.toString().lowercase(Locale.ROOT)
        val standard = Regex("^0000([0-9a-f]{4})-0000-1000-8000-00805f9b34fb$")
            .matchEntire(normalized)
        val assigned = standard?.groupValues?.get(1)?.toIntOrNull(16)
        return knownServices[assigned] ?: "Serviço não classificado"
    }
}
