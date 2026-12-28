package br.com.xwatch.xs1

/** Validates untrusted diagnostic JSON fields before local persistence. */
object DiagnosticImportPolicy {
    fun valid(timestamp: Long, version: String, report: String, now: Long): Boolean =
        timestamp > 0 &&
            timestamp <= now + 86_400_000L &&
            version.length <= 64 &&
            report.isNotBlank() &&
            report.length <= 200_000
}
