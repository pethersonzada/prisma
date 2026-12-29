package br.com.xwatch.xs1

/**
 * Subconjunto estritamente informativo do protocolo IDO/VeryFit.
 * Evidência de referência: Toobur A200, não validada ainda no XS-1.
 * Nunca aceita comandos arbitrários, SET, BIND, OTA ou reset.
 */
object IdoDeviceInfo {
    val request: ByteArray get() = byteArrayOf(0x02, 0x01)
    const val SERVICE = "00000af0-0000-1000-8000-00805f9b34fb"
    const val WRITE = "00000af6-0000-1000-8000-00805f9b34fb"
    const val BULK_WRITE = "00000af1-0000-1000-8000-00805f9b34fb"
    const val BULK_NOTIFY = "00000af2-0000-1000-8000-00805f9b34fb"
    const val NOTIFY = "00000af7-0000-1000-8000-00805f9b34fb"

    data class Info(
        val deviceId: Int,
        val firmwareCode: Int,
        val mode: Int,
        val batteryStatus: Int,
        val batteryPercent: Int
    ) {
        fun summary(): String =
            "IDO GET 02 01: deviceId=0x%04X, firmwareCode=%d, modo=%d, estadoBateria=%d, bateria=%d%%"
                .format(deviceId, firmwareCode, mode, batteryStatus, batteryPercent)
    }

    fun decode(packet: ByteArray): Info? {
        if (packet.size < 8 || packet[0] != 0x02.toByte() || packet[1] != 0x01.toByte()) return null
        val battery = packet[7].toInt() and 0xff
        if (battery > 100) return null
        return Info(
            (packet[2].toInt() and 0xff) or ((packet[3].toInt() and 0xff) shl 8),
            packet[4].toInt() and 0xff,
            packet[5].toInt() and 0xff,
            packet[6].toInt() and 0xff,
            battery
        )
    }
}
