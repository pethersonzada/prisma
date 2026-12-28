package br.com.xwatch.xs1

import java.util.Locale

/** Compares observed service UUIDs, not inferred device capabilities. */
object GattReportComparison {
    private val service = Regex("(?m)^\\s*Serviço: ([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?= \\|)")
    fun services(report: String): Set<String> = service.findAll(report)
        .map { it.groupValues[1].lowercase(Locale.ROOT) }.toSet()

    fun compare(previous: String, current: String): Pair<Set<String>, Set<String>> {
        val before = services(previous)
        val after = services(current)
        return (after - before) to (before - after)
    }
}
