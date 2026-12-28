package br.com.xwatch.xs1

/** Keeps the most recent sessions, independent of import order. */
object DiagnosticHistoryOrder {
    fun <T> newestFirst(items: List<T>, limit: Int, timestamp: (T) -> Long): List<T> {
        require(limit > 0) { "Limite de sessões inválido" }
        return items.sortedByDescending(timestamp).take(limit)
    }
}
