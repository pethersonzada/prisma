package br.com.xwatch.xs1

/** Protocol facts from ID115Constants / TooburSupport; ATT success is not device acceptance. */
object IdoControlProtocol {
    fun findWatch(start: Boolean) = byteArrayOf(6, 4, if (start) 0 else 1)
    fun alarm(slot: Int, enabled: Boolean, hour: Int, minute: Int, repeat: Int = 0): ByteArray {
        require(slot in 0..255 && hour in 0..23 && minute in 0..59 && repeat in 0..127)
        return byteArrayOf(3, 2, slot.toByte(), (if (enabled) 0xAA else 0x55).toByte(), 0, hour.toByte(), minute.toByte(), repeat.toByte(), 0)
    }
}
