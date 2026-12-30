package br.com.xwatch.xs1

/** Estado observado da consulta na sessão, sem inferir capacidade de gravação. */
internal object WatchfaceQueryStatus {
    fun label(responseReceived: Boolean, timedOut: Boolean, started: Boolean): String = when {
        responseReceived -> "resposta recebida"
        timedOut -> "timeout"
        started -> "solicitada sem resposta"
        else -> "não iniciada"
    }
}
