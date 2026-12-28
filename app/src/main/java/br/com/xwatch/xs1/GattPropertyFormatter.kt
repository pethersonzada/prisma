package br.com.xwatch.xs1

/**
 * Máscaras definidas pela especificação GATT e expostas pelo Android.
 * Descrever uma propriedade não significa que a operação foi executada.
 */
object GattPropertyFormatter {
    private val properties = listOf(
        0x01 to "BROADCAST",
        0x02 to "READ",
        0x04 to "WRITE_NO_RESPONSE",
        0x08 to "WRITE",
        0x10 to "NOTIFY",
        0x20 to "INDICATE",
        0x40 to "SIGNED_WRITE",
        0x80 to "EXTENDED_PROPS"
    )

    fun describe(flags: Int): String {
        val names = properties.filter { (bit, _) -> flags and bit != 0 }.map { it.second }
        val unknown = flags and 0xff.inv()
        val result = if (names.isEmpty()) "Nenhuma propriedade reconhecida" else names.joinToString(", ")
        return if (unknown == 0) result else "$result, bits desconhecidos: 0x${unknown.toUInt().toString(16)}"
    }
}
