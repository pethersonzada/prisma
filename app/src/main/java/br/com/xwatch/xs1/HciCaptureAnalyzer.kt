package br.com.xwatch.xs1

import java.io.ByteArrayOutputStream

/** Offline, read-only summary of Android btsnoop HCI capture files. */
object HciCaptureAnalyzer {
    data class Traffic(val packets: Int, val bytes: Long, val largest: Int, val healthHeaders: Int, val configHeaders: Int, val markers: Set<String> = emptySet())
    data class ServerSummary(
        val remote: Boolean,
        val handles: Map<String, Int>,
        val uuids: Map<String, String>,
        val traffic: Map<String, Traffic> = emptyMap()
    )
    data class ConnectionSummary(
        val id: Int,
        val acl: Int,
        val att: Map<Int, Int>,
        val servers: List<ServerSummary>,
        val discarded: Int,
        val uncorrelatedReadByType: Int
    )
    data class Summary(val records: Int, val acl: Int, val connections: List<ConnectionSummary>) {
        val connectionCount: Int get() = connections.size

        fun display(): String = buildString {
            append("Registros HCI: $records; pacotes ACL: $acl; conexões ACL observadas: $connectionCount\n")
            connections.forEach { connection ->
                append("\nConexão ${connection.id}: ${connection.acl} pacotes ACL\n")
                connection.att.toSortedMap().forEach { (opcode, count) ->
                    append("Opcode ATT 0x%02X: %d\n".format(opcode, count))
                }
                connection.servers.forEach { server ->
                    append(if (server.remote) "Servidor GATT remoto\n" else "Servidor GATT local\n")
                    server.handles.toSortedMap().forEach { (key, count) -> append("Handle $key: $count\n") }
                    server.uuids.toSortedMap().forEach { (handle, uuid) -> append("$handle = $uuid\n") }
                    server.traffic.entries.sortedWith(compareByDescending<Map.Entry<String,Traffic>> { it.value.bytes }.thenBy { it.key }).forEach { (key, t) ->
                        val handle = key.substringBefore(" /")
                        val uuid = server.uuids[handle]
                        val normal = uuid in setOf("0x0AF6", "0x0AF7", "00000af600001000800000805f9b34fb", "00000af700001000800000805f9b34fb")
                        val classification = when {
                            t.healthHeaders > 0 -> "cabeçalho de saúde v3 observado"
                            t.markers.any { it in setOf("DFU","OTA","FIRMWARE") } -> "pista textual OTA/DFU; não confirmado"
                            t.markers.any { it in setOf("WATCHFACE","DIAL") } -> "pista textual de mostrador; não confirmado"
                            t.configHeaders > 0 && t.bytes < 1024 -> "controle candidato"
                            t.bytes >= 1024 || t.packets >= 20 -> if (normal) "volume alto no canal normal" else "transferência candidata fora do canal normal (ou UUID desconhecido)"
                            else -> "sem classificação"
                        }
                        append("Tráfego $key: ${t.packets} PDUs, ${t.bytes} bytes de valor, média ${if(t.packets>0)t.bytes/t.packets else 0}, máximo ${t.largest}; $classification; marcadores ${t.markers.sorted().joinToString(",").ifEmpty{"nenhum"}}\n")
                    }
                }
                append("ACK ATT de escrita na conexão: ${connection.att[0x13] ?: 0} (não é confirmação de mostrador).\n")
                append("Fragmentos sem contexto ou PDUs descartadas: ${connection.discarded}\n")
                append("Respostas Read By Type sem requisição correspondente: ${connection.uncorrelatedReadByType}\n")
            }
            append("\nSomente PDUs ATT completas no CID fixo 0x0004 são contabilizadas. ")
            append("UUIDs de características em Read By Type exigem requisição 0x2803 observada.\n")
            append("Conexões numeradas pela ordem da captura; nenhuma delas identifica por si só o relógio.\n")
            append("Nenhum endereço, chave ou payload bruto é exibido. Volume não distingue mostrador de OTA/DFU; exige evidência adicional.")
        }
    }

    private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 255
    private fun be32(b: ByteArray, i: Int): Long =
        (0..3).fold(0L) { n, j -> (n shl 8) or u8(b, i + j).toLong() }
    private fun le16(b: ByteArray, i: Int): Int = u8(b, i) or (u8(b, i + 1) shl 8)
    private fun hex16(value: Int): String = "0x%04X".format(value)
    private fun uuid(b: ByteArray, pos: Int, size: Int): String =
        if (size == 2) hex16(le16(b, pos))
        else (15 downTo 0).joinToString("") { "%02x".format(u8(b, pos + it)) }

    private class Server(val remote: Boolean) {
        val handles = sortedMapOf<String, Int>()
        val uuids = sortedMapOf<String, String>()
        val traffic = sortedMapOf<String, Traffic>()
        fun record(key: String, pdu: ByteArray) {
            val n = pdu.size - 7
            if (n < 0) return
            val v3 = n >= 10 && pdu[7] == 0x33.toByte() &&
                pdu[8] == 0xDA.toByte() && pdu[9] == 0xAD.toByte() &&
                pdu[10] == 0xDA.toByte() && pdu[11] == 0xAD.toByte()
            val cmd = if (v3) le16(pdu, 15) else -1
            val legacyConfig = n >= 2 && u8(pdu, 7) in setOf(2,3,4,6)
            val old = traffic[key] ?: Traffic(0,0,0,0,0)
            // Only bounded literal protocol hints, never arbitrary printable text from health/notifications.
            val ascii = pdu.copyOfRange(7,minOf(pdu.size,7+512)).toString(Charsets.US_ASCII).uppercase(java.util.Locale.ROOT)
            val markers = setOf("DFU","OTA","FIRMWARE","WATCHFACE","DIAL","NRF52","RTL8762","GR5515","APOLLO3")
                .filter { Regex("(?<![A-Z0-9])"+it+"(?![A-Z0-9])").containsMatchIn(ascii) }.toSet()
            traffic[key] = Traffic(old.packets + 1, old.bytes + n, maxOf(old.largest,n),
                old.healthHeaders + if (cmd in setOf(4,5)) 1 else 0,
                old.configHeaders + if (cmd == 9 || legacyConfig) 1 else 0, old.markers + markers)
        }
        fun summary() = ServerSummary(remote, handles.toMap(), uuids.toMap(), traffic.toMap())
    }

    private class Fragment(val expected: Int) {
        val bytes = ByteArrayOutputStream()
    }

    private class Connection(val id: Int) {
        var acl = 0
        var discarded = 0
        var uncorrelatedReadByType = 0
        val att = sortedMapOf<Int, Int>()
        // btsnoop direction bit: 0 host -> controller, 1 controller -> host.
        val fragments = arrayOfNulls<Fragment>(2)
        // One outstanding Read By Type request per direction on the fixed ATT bearer.
        val readByType = arrayOfNulls<Boolean>(2)
        val servers = arrayOf(Server(false), Server(true))

        fun discard(direction: Int) {
            fragments[direction] = null
            readByType.fill(null)
            discarded++
        }

        fun finish() {
            for (direction in fragments.indices) {
                if (fragments[direction] != null) discard(direction)
            }
        }

        fun summary() = ConnectionSummary(
            id, acl, att.toMap(),
            servers.filter { it.handles.isNotEmpty() || it.uuids.isNotEmpty() }.map { it.summary() },
            discarded, uncorrelatedReadByType
        )

        fun processPdu(direction: Int, pdu: ByteArray) {
            if (pdu.size < 5 || le16(pdu, 2) != 4) return
            val opcode = u8(pdu, 4)
            val size = pdu.size - 4
            att[opcode] = (att[opcode] ?: 0) + 1
            val opposite = 1 - direction
            val fromServer = servers[direction]
            val toServer = servers[opposite]

            // A different request on the same bearer supersedes stale discovery context.
            if (opcode in setOf(0x02, 0x04, 0x06, 0x0A, 0x0C, 0x0E, 0x10, 0x12, 0x16, 0x18, 0x20)) {
                readByType[direction] = null
            }
            when (opcode) {
                0x08 -> {
                    // Read By Type request: start/end handles followed by a 16- or 128-bit type UUID.
                    readByType[direction] = when (size) {
                        7 -> le16(pdu, 9) == 0x2803
                        21 -> uuid(pdu, 9, 16) == "0000280300001000800000805f9b34fb"
                        else -> null
                    }
                }
                0x01 -> {
                    if (size >= 2 && u8(pdu, 5) == 0x08) readByType[opposite] = null
                }
                0x09 -> {
                    val characteristic = readByType[opposite]
                    readByType[opposite] = null
                    if (characteristic == null) uncorrelatedReadByType++
                    if (characteristic == true && size >= 2) {
                        // Characteristic declaration: declaration handle, properties, VALUE handle, UUID.
                        // Other Read By Type responses can have the same entry width; never infer their UUIDs.
                        val width = u8(pdu, 5)
                        if ((width == 7 || width == 21) && size > 2 && (size - 2) % width == 0) {
                            var i = 6
                            while (i + width <= pdu.size) {
                                val declaration = le16(pdu, i)
                                val value = le16(pdu, i + 3)
                                if (declaration != 0 && value > declaration) {
                                    fromServer.uuids[hex16(value)] = uuid(pdu, i + 5, width - 5)
                                }
                                i += width
                            }
                        }
                    }
                }
                0x05 -> {
                    if (size >= 2) {
                        val width = when (u8(pdu, 5)) { 1 -> 4; 2 -> 18; else -> 0 }
                        if (width > 0 && size > 2 && (size - 2) % width == 0) {
                            var i = 6
                            while (i + width <= pdu.size) {
                                val handle = le16(pdu, i)
                                if (handle != 0) fromServer.uuids[hex16(handle)] = uuid(pdu, i + 2, width - 2)
                                i += width
                            }
                        }
                    }
                }
            }
            if (size >= 3 && opcode in setOf(0x0A, 0x12, 0x1B, 0x1D, 0x52)) {
                val server = if (opcode == 0x1B || opcode == 0x1D) fromServer else toServer
                val key = "${hex16(le16(pdu, 5))} / opcode 0x%02X".format(opcode)
                server.handles[key] = (server.handles[key] ?: 0) + 1
                if (opcode != 0x0A) server.record(key, pdu)
            }
        }

        fun processAcl(bytes: ByteArray, start: Int, n: Int, direction: Int) {
            acl++
            val boundary = (le16(bytes, start + 1) shr 12) and 3
            val length = le16(bytes, start + 3)
            // A truncated snoop record cannot be safely concatenated with subsequent fragments.
            if (length != n - 5) {
                discard(direction)
                return
            }
            val payloadStart = start + 5
            if (boundary == 1) {
                val fragment = fragments[direction]
                if (fragment == null || length == 0 || length > fragment.expected - fragment.bytes.size()) {
                    discard(direction)
                    return
                }
                fragment.bytes.write(bytes, payloadStart, length)
                if (fragment.bytes.size() == fragment.expected) {
                    fragments[direction] = null
                    processPdu(direction, fragment.bytes.toByteArray())
                }
                return
            }

            // PB 0/2 = first fragment; PB 3 = complete L2CAP PDU.
            // A new start replaces an incomplete PDU in the same direction only.
            if (fragments[direction] != null) discard(direction)
            if (length < 4) {
                discard(direction)
                return
            }
            val expected = 4 + le16(bytes, payloadStart)
            if (length > expected || (boundary == 3 && length != expected)) {
                discard(direction)
                return
            }
            if (length == expected) {
                processPdu(direction, bytes.copyOfRange(payloadStart, payloadStart + length))
            } else {
                fragments[direction] = Fragment(expected).apply {
                    this.bytes.write(bytes, payloadStart, length)
                }
            }
        }
    }

    fun analyze(bytes: ByteArray): Summary {
        require(bytes.size >= 16 && bytes.size <= 8_000_000 && bytes.copyOfRange(0, 8).contentEquals(
            byteArrayOf(98, 116, 115, 110, 111, 111, 112, 0)
        )) { "Cabeçalho btsnoop inválido ou tamanho excessivo" }
        require(be32(bytes, 8) == 1L && be32(bytes, 12) == 1002L) { "Formato btsnoop não suportado" }
        var pos = 16
        var records = 0
        var acl = 0
        var lastDropped: Long? = null
        val active = mutableMapOf<Int, Connection>()
        val connections = mutableListOf<Connection>()

        while (pos < bytes.size) {
            require(bytes.size - pos >= 24 && records < 100_000) { "Captura incompleta ou excessiva" }
            val original = be32(bytes, pos)
            val size = be32(bytes, pos + 4)
            require(size <= original && size <= 1_048_576L &&
                size <= bytes.size.toLong() - pos - 24) { "Registro inválido" }
            val dropped = be32(bytes, pos + 12)
            if (lastDropped != null && dropped != lastDropped) {
                // Capture loss can hide a continuation, response or disconnect; start fresh.
                active.values.forEach { it.finish() }
                active.clear()
            }
            lastDropped = dropped
            val start = pos + 24
            val n = size.toInt()
            records++
            if (n >= 5 && u8(bytes, start) == 2) {
                acl++
                val handle = le16(bytes, start + 1) and 0x0FFF
                val connection = active.getOrPut(handle) {
                    Connection(connections.size + 1).also { connections.add(it) }
                }
                connection.processAcl(bytes, start, n, (be32(bytes, pos + 8) and 1L).toInt())
            } else if (n >= 3 && u8(bytes, start) == 4 && u8(bytes, start + 2) == n - 3) {
                // A controller may reuse an ACL handle after disconnect or a new connection event.
                // Never let the old GATT map or pending fragments cross that boundary.
                val event = u8(bytes, start + 1)
                val handle = when {
                    n >= 7 && event == 0x05 && u8(bytes, start + 3) == 0 -> le16(bytes, start + 4)
                    n >= 6 && event == 0x03 && u8(bytes, start + 3) == 0 -> le16(bytes, start + 4)
                    n >= 7 && event == 0x3E && u8(bytes, start + 3) in setOf(0x01, 0x0A, 0x29) &&
                        u8(bytes, start + 4) == 0 -> le16(bytes, start + 5)
                    else -> null
                }
                if (handle != null) active.remove(handle and 0x0FFF)?.finish()
            }
            pos = start + n
        }
        connections.forEach { it.finish() }
        return Summary(records, acl, connections.map { it.summary() })
    }
}
