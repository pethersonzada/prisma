package br.com.xwatch.xs1

/**
 * Uma solicitação por vez. A notificação pode chegar antes da confirmação ATT.
 * Uma resposta só é entregue quando os dois eventos foram recebidos.
 */
class IdoQueryExchange(private val query: IdoQueries.Query, private val channels: Set<String>) {
    private var acknowledged = false
    private var delivered = false
    private var reply: IdoQueries.Reply? = null

    fun notification(channel: String, packet: ByteArray): IdoQueries.Reply? {
        if (delivered || channel !in channels || reply != null) return null
        reply = IdoQueries.parse(query, packet)
        return complete()
    }

    fun acknowledge(): IdoQueries.Reply? {
        acknowledged = true
        return complete()
    }

    private fun complete(): IdoQueries.Reply? {
        val result = reply ?: return null
        if (!acknowledged || delivered) return null
        delivered = true
        return result
    }
}
