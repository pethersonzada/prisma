package br.com.xwatch.xs1

/**
 * Compara respostas informativas de sessões distintas sem atribuir significado aos bytes.
 * Nunca autoriza comandos ou transferência para o relógio.
 */
internal object IdoEvidenceComparison {
    data class Difference(val offset: Int, val first: Int?, val second: Int?)
    data class Result(val identical: Boolean, val differences: List<Difference>)

    fun compare(query: IdoQueries.Query, first: ByteArray, second: ByteArray): Result? {
        if (query != IdoQueries.Query.FEATURES && query != IdoQueries.Query.EXTENDED_FEATURES) return null
        if (IdoQueries.parse(query, first) == null || IdoQueries.parse(query, second) == null) return null
        val differences = (2 until maxOf(first.size, second.size)).mapNotNull { index ->
            val a = first.getOrNull(index)?.toInt()?.and(0xFF)
            val b = second.getOrNull(index)?.toInt()?.and(0xFF)
            if (a == b) null else Difference(index, a, b)
        }
        return Result(differences.isEmpty(), differences)
    }
}
