package br.com.xwatch.xs1

/** Validates untrusted diagnostic JSON fields before local persistence. */
object DiagnosticImportPolicy {
    private const val MAX_REPORT_LENGTH = 200_000
    private const val MAX_VERSION_LENGTH = 64
    private const val MAX_FUTURE_SKEW_MS = 86_400_000L

    fun valid(timestamp: Long, version: String, report: String, now: Long): Boolean {
        if (now <= 0 || now > Long.MAX_VALUE - MAX_FUTURE_SKEW_MS) return false
        if (timestamp <= 0 || timestamp > now + MAX_FUTURE_SKEW_MS) return false
        if (version.length > MAX_VERSION_LENGTH || version.any { it.isISOControl() }) return false
        if (report.isBlank() || report.length > MAX_REPORT_LENGTH) return false
        // NUL and non-text control bytes are not valid in a human-readable diagnostic export.
        if (report.any { it == '\u0000' || (it.isISOControl() && it != '\n' && it != '\r' && it != '\t') }) return false
        return true
    }
}
