package br.com.xwatch.xs1

/** Wire facts from TOOBUR captures; no raw commands or firmware transfer. */
object IdoSettingsProtocol {
    enum class Kind(val label: String) { WAKE("Levantar pulso"), HEART_RATE("FC contínua") }
    data class Request(val kind: Kind, val enabled: Boolean, val interval: Int = 300)
    val intervals = listOf(5, 60, 180, 300, 600, 900, 1800, 255)
    fun legacy(request: Request): ByteArray = when (request.kind) {
        Kind.WAKE -> byteArrayOf(3, 0x28, (if (request.enabled) 0xAA else 0x55).toByte(), 5, 1, 0, 0, 23, 59)
        Kind.HEART_RATE -> byteArrayOf(3, 0x25, (if (request.enabled) 0x88 else 0x55).toByte())
    }
    fun crc(bytes: ByteArray, start: Int, end: Int): Int {
        var result = 65535
        for (i in start until end) {
            result = result xor ((bytes[i].toInt() and 255) shl 8)
            repeat(8) {
                val high = result and 32768 != 0
                result = (result shl 1) and 65535
                if (high) result = result xor 0x1021
            }
        }
        return result
    }
    private fun ByteArray.putLe(index: Int, size: Int, value: Long) {
        repeat(size) { this[index + it] = (value ushr (8 * it)).toByte() }
    }
    fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 255) or ((b[i + 1].toInt() and 255) shl 8)
    fun heartRate(request: Request, sequence: Int, epochSeconds: Long): ByteArray {
        require(request.kind == Kind.HEART_RATE && request.interval in intervals && sequence in 0..65535)
        val bytes = ByteArray(26)
        val header = byteArrayOf(0x33, 0xDA.toByte(), 0xAD.toByte(), 0xDA.toByte(), 0xAD.toByte(), 1, 23, 0, 9, 0)
        header.copyInto(bytes)
        bytes.putLe(10, 2, sequence.toLong())
        bytes.putLe(12, 4, epochSeconds)
        bytes[16] = (if (request.enabled) 0xCC else 0xAA).toByte()
        bytes.putLe(22, 2, request.interval.toLong())
        bytes.putLe(24, 2, crc(bytes, 1, 24).toLong())
        return bytes
    }

    /** Matching response is evidence only; the firmware status of v3 HR is not established. */
    class Exchange(val request: Request, val sequence: Int?, val channels: Set<String>, val frame: ByteArray) {
        val chunks = frame.toList().chunked(20).map { it.toByteArray() }
        private var written = 0
        private var response: String? = null
        private var collecting = ByteArray(0)
        private var delivered = false
        val nextChunk: ByteArray? get() = chunks.getOrNull(written)
        fun acknowledge(): String? {
            if (written < chunks.size) written++
            return result()
        }
        fun isRelevant(channel: String, packet: ByteArray): Boolean =
            channel in channels && if (sequence == null) {
                packet.size >= 2 && packet[0] == 3.toByte() && packet[1] == frame[1]
            } else {
                channel == IdoDeviceInfo.BULK_NOTIFY && packet.isNotEmpty() && packet[0] == 0x33.toByte() &&
                    (collecting.isNotEmpty() || (packet.size >= 12 && u16(packet, 8) == 9 && u16(packet, 10) == sequence))
            }
        fun receive(channel: String, packet: ByteArray): String? {
            if (delivered || response != null || channel !in channels || packet.isEmpty() || packet.size > 512) return null
            if (sequence == null) {
                if (packet.size !in 3..20 || packet[0] != 3.toByte() || packet[1] != frame[1]) return null
                response = if (packet.size == 20 && packet.drop(2).all { it == 0.toByte() })
                    "ACK compatível com a referência; confira no relógio"
                else "Resposta não homologada; estado não confirmado"
            } else {
                if (channel != IdoDeviceInfo.BULK_NOTIFY) return null
                val magic = byteArrayOf(0x33, 0xDA.toByte(), 0xAD.toByte(), 0xDA.toByte(), 0xAD.toByte())
                if (packet.size >= 12 && packet.take(5) == magic.toList()) {
                    collecting = packet.copyOf()
                } else if (collecting.isNotEmpty() && packet[0] == 0x33.toByte()) {
                    collecting += packet.copyOfRange(1, packet.size)
                } else return null
                val expected = u16(collecting, 6) + 3
                if (expected !in 14..512 || collecting.size > expected) { collecting = ByteArray(0); return null }
                if (collecting.size != expected) return null
                val data = collecting
                collecting = ByteArray(0)
                if (u16(data, 8) != 9 || u16(data, 10) != sequence ||
                    crc(data, 1, data.size - 2) != u16(data, data.size - 2)) return null
                response = "Resposta v3 com sequência e CRC válidos; aplicação da configuração ainda não confirmada"
            }
            return result()
        }
        private fun result(): String? {
            if (delivered || written != chunks.size) return null
            val value = response ?: return null
            delivered = true
            return value
        }
    }
}
