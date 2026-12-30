package br.com.xwatch.xs1

/**
 * Consultas informativas IDO. 02 01, 02 02 e 02 07 já foram observados em sessões físicas do XS-1.
 * Os layouts adicionais são hipóteses de compatibilidade com TOOBUR A200.
 */
object IdoQueries {
    enum class Query(val code: Int, val label: String) {
        DEVICE_INFO(0x01, "Identificação"),
        FEATURES(0x02, "Funcionalidades"),
        BATTERY(0x05, "Bateria"),
        EXTENDED_FEATURES(0x07, "Funcionalidades estendidas"),
        LIVE_DATA(0xA0, "Atividade instantânea")
    }

    data class Battery(val type: Int, val millivolts: Int?, val status: Int, val percent: Int) {
        val stateLabel: String get() = when (status) {
            0 -> "normal"
            1 -> "carregando"
            2 -> "carga completa"
            3 -> "bateria baixa"
            else -> "estado desconhecido ($status)"
        }
        fun summary(): String = "$percent%, ${millivolts?.let { "$it mV" } ?: "tensão indisponível"}, $stateLabel"
    }

    data class LiveData(val steps: Long, val recordedMinutes: Long, val meters: Long, val goals: Long, val lastHeartRate: Int?) {
        fun summary(): String = "$steps passos, $meters m, $recordedMinutes min registrados, " +
            "metas=$goals, último HR=${lastHeartRate?.let { "$it bpm" } ?: "indisponível"}"
    }

    data class Reply(
        val query: Query,
        val rawHex: String,
        val deviceInfo: IdoDeviceInfo.Info? = null,
        val battery: Battery? = null,
        val liveData: LiveData? = null
    ) {
        fun summary(): String = deviceInfo?.summary() ?: battery?.let { "IDO GET 02 05: ${it.summary()}" }
            ?: liveData?.let { "IDO GET 02 A0: ${it.summary()}" } ?: "Resposta ${query.label} (HEX)"
    }

    fun request(query: Query): ByteArray = byteArrayOf(0x02, query.code.toByte())

    fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    private fun u8(packet: ByteArray, i: Int) = packet[i].toInt() and 0xFF
    private fun u32(packet: ByteArray, i: Int): Long =
        (0..3).sumOf { u8(packet, i + it).toLong() shl (it * 8) }

    fun parse(expected: Query, packet: ByteArray): Reply? {
        if (packet.size !in 3..512 || u8(packet, 0) != 2 || u8(packet, 1) != expected.code) return null
        val raw = hex(packet)
        return when (expected) {
            Query.DEVICE_INFO -> Reply(expected, raw, deviceInfo = IdoDeviceInfo.decode(packet) ?: return null)
            Query.BATTERY -> {
                if (packet.size < 7 || u8(packet, 6) > 100) return null
                val mv = u8(packet, 3) + 256 * u8(packet, 4)
                Reply(expected, raw, battery = Battery(u8(packet, 2), mv.takeIf { it != 0 && it != 0xFFFF },
                    u8(packet, 5), u8(packet, 6)))
            }
            Query.LIVE_DATA -> {
                if (packet.size < 19) return null
                Reply(expected, raw, liveData = LiveData(u32(packet, 2), u32(packet, 6), u32(packet, 10),
                    u32(packet, 14), u8(packet, 18).takeIf { it in 1..254 }))
            }
            else -> Reply(expected, raw)
        }
    }
}
