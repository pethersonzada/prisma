package br.com.xwatch.xs1

/**
 * Allowlist de consultas somente informativas do protocolo IDO/VeryFit.
 * Comandos diferentes de 02 01 ainda não foram validados no XS-1.
 * Este módulo não transmite dados: a UI deve solicitar confirmação manual.
 */
object IdoQueries {
    enum class Query(val code: Int, val label: String) {
        DEVICE_INFO(0x01, "Identificação"),
        FEATURES(0x02, "Funcionalidades"),
        BATTERY(0x05, "Bateria"),
        EXTENDED_FEATURES(0x07, "Funcionalidades estendidas")
    }

    data class Reply(val query: Query, val rawHex: String, val deviceInfo: IdoDeviceInfo.Info?)

    fun request(query: Query): ByteArray = byteArrayOf(0x02, query.code.toByte())

    fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    /**
     * Não deduz suporte a funcionalidades ou bateria de respostas desconhecidas.
     * Rejeita respostas truncadas, de outro comando ou excessivamente grandes.
     */
    fun parse(expected: Query, packet: ByteArray): Reply? {
        if (packet.size !in 3..512 ||
            (packet[0].toInt() and 0xFF) != 0x02 ||
            (packet[1].toInt() and 0xFF) != expected.code) return null
        // A resposta de identificação exige o pacote completo; não aceitar
        // apenas o cabeçalho como sucesso da consulta.
        val info = if (expected == Query.DEVICE_INFO) {
            IdoDeviceInfo.decode(packet) ?: return null
        } else null
        return Reply(expected, hex(packet), info)
    }
}
