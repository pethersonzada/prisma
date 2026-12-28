package br.com.xwatch.xs1

/** Decodes only explicitly supported, read-only Bluetooth SIG characteristics. */
object StandardGattDecoder {
    fun decode(id: String, value: ByteArray): String? = when (id.lowercase()) {
        "2a00" -> if (value.isEmpty()) "Nome GAP: resposta inválida" else "Nome GAP: " + value.toString(Charsets.UTF_8).take(64).replace(Regex("[\\p{Cntrl}]"), "?")
        "2a01" -> if (value.size == 2) "Aparência GAP: 0x" +
            ((value[0].toInt() and 255) or ((value[1].toInt() and 255) shl 8)).toString(16)
            else "Aparência GAP: resposta inválida"
        "2a19" -> if (value.size != 1 || (value[0].toInt() and 255) > 100) "Bateria: resposta inválida"
            else "Bateria: ${(value[0].toInt() and 255)}%"
        else -> null
    }
}
