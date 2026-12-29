package br.com.xwatch.xs1

/** Offline, read-only summary of Android btsnoop HCI capture files. */
object HciCaptureAnalyzer {
    data class Summary(val records: Int, val acl: Int, val att: Map<Int, Int>, val handles: Map<String, Int>) {
        fun display(): String = buildString {
            append("Registros HCI: $records; pacotes ACL: $acl\n")
            att.toSortedMap().forEach { (opcode, count) ->
                append("Opcode ATT 0x%02X: %d\n".format(opcode, count))
            }
            handles.toSortedMap().forEach { (key, count) -> append("Handle $key: $count\n") }
            append("Somente pacotes ATT completos em ACL são contabilizados.\n")
            append("Nenhum endereço, chave ou payload é exibido.")
        }
    }
    private fun be32(b: ByteArray, i: Int): Long =
        (0..3).fold(0L) { n, j -> (n shl 8) or (b[i + j].toLong() and 255) }
    private fun le16(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 255) or ((b[i + 1].toInt() and 255) shl 8)

    fun analyze(bytes: ByteArray): Summary {
        require(bytes.size >= 16 && bytes.copyOfRange(0, 8).contentEquals(
            byteArrayOf(98, 116, 115, 110, 111, 111, 112, 0)
        )) { "Cabeçalho btsnoop inválido" }
        require(be32(bytes, 8) == 1L && be32(bytes, 12) == 1002L) {
            "Formato btsnoop não suportado"
        }
        var pos = 16
        var records = 0
        var acl = 0
        val att = sortedMapOf<Int, Int>()
        val handles = sortedMapOf<String, Int>()
        while (pos < bytes.size) {
            require(bytes.size - pos >= 24 && records < 100_000) { "Captura incompleta ou excessiva" }
            val original = be32(bytes, pos)
            val size = be32(bytes, pos + 4)
            require(size <= original && size <= 1_048_576L &&
                size <= bytes.size.toLong() - pos - 24) { "Registro inválido" }
            val start = pos + 24
            val n = size.toInt()
            records++
            if (n >= 10 && (bytes[start].toInt() and 255) == 2) {
                acl++
                val boundary = (le16(bytes, start + 1) shr 12) and 3
                val payload = le16(bytes, start + 3)
                if (boundary != 1 && payload >= 5 && payload <= n - 5 &&
                    le16(bytes, start + 7) == 4 &&
                    le16(bytes, start + 5) >= 1 &&
                    le16(bytes, start + 5) <= payload - 4) {
                    val opcode = bytes[start + 9].toInt() and 255
                    att[opcode] = (att[opcode] ?: 0) + 1
                    if (opcode in setOf(0x0A, 0x12, 0x1B, 0x1D, 0x52) &&
                        le16(bytes, start + 5) >= 3 && n >= 12) {
                        val key = "0x%04X / opcode 0x%02X".format(le16(bytes, start + 10), opcode)
                        handles[key] = (handles[key] ?: 0) + 1
                    }
                }
            }
            pos = start + n
        }
        return Summary(records, acl, att, handles)
    }
}
