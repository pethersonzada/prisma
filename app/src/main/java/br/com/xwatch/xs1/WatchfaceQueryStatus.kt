package br.com.xwatch.xs1

/** Estado observado da consulta na sessão, sem inferir capacidade de gravação. */
internal object WatchfaceQueryStatus {
    /**
     * Simula a transição de sessão para diagnóstico sem depender do Android.
     * Um timeout encerra a consulta ativa; uma reconexão reinicia apenas os dados
     * da conexão, mantendo o registro histórico separado.
     */
    data class Snapshot(
        val responseReceived: Boolean = false,
        val timedOut: Boolean = false,
        val started: Boolean = false,
        val active: Boolean = false,
        val historicalTimeout: Boolean = false
    ) {
        fun start(): Snapshot = copy(responseReceived = false, timedOut = false, started = true, active = true)
        fun receive(): Snapshot = copy(responseReceived = true, active = false)
        fun timeout(): Snapshot = copy(timedOut = true, active = false, historicalTimeout = true)
        fun reconnect(): Snapshot = Snapshot(historicalTimeout = historicalTimeout)
        fun label(): String = WatchfaceQueryStatus.label(responseReceived, timedOut, started, active)

        companion object {
            fun observed(responseReceived: Boolean, timedOut: Boolean, started: Boolean, active: Boolean): Snapshot =
                Snapshot(responseReceived, timedOut, started, active)
        }
    }

    fun label(responseReceived: Boolean, timedOut: Boolean, started: Boolean, active: Boolean = false): String = when {
        responseReceived -> "resposta recebida"
        timedOut -> "timeout"
        started && active -> "em andamento"
        started -> "solicitada sem resposta"
        else -> "não iniciada"
    }
}
