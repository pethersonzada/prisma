package br.com.xwatch.xs1

/** Protocol facts from ID115Constants / TooburSupport; ATT success is not device acceptance. */
object IdoControlProtocol {
    const val ALARM_SLOTS = 5
    fun restart() = byteArrayOf(0xF0.toByte(), 1)
    fun allowed(packet: ByteArray): Boolean =
        packet.contentEquals(findWatch(true)) || packet.contentEquals(findWatch(false)) ||
        packet.contentEquals(restart()) ||
        (packet.size == 9 && packet[0] == 3.toByte() && packet[1] == 2.toByte() &&
            packet[2].toInt() in 0 until ALARM_SLOTS && packet[3] in byteArrayOf(0xAA.toByte(), 0x55) &&
            packet[4] == 0.toByte() && packet[5].toInt() in 0..23 && packet[6].toInt() in 0..59 &&
            packet[7].toInt() in 0..127 && packet[8] == 0.toByte())

    fun findWatch(start: Boolean) = byteArrayOf(6, 4, if (start) 0 else 1)
    fun alarm(slot: Int, enabled: Boolean, hour: Int, minute: Int, repeat: Int = 0): ByteArray {
        require(slot in 0 until ALARM_SLOTS && hour in 0..23 && minute in 0..59 && repeat in 0..127)
        return byteArrayOf(3, 2, slot.toByte(), (if (enabled) 0xAA else 0x55).toByte(), 0, hour.toByte(), minute.toByte(), repeat.toByte(), 0)
    }
}
