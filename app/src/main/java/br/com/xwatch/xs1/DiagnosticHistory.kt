package br.com.xwatch.xs1

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Stores only sanitized diagnostic text in app-private preferences. */
class DiagnosticHistory(context: Context) {
    private val prefs = context.getSharedPreferences("diagnosticos", Context.MODE_PRIVATE)

    fun all(): List<DiagnosticSession> = allStored().take(retention())

    private fun allStored(): List<DiagnosticSession> = try {
        val array = JSONArray(prefs.getString("sessions", "[]"))
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val time = item.optLong("time", 0)
            val report = item.optString("report", "")
            if (time <= 0 || report.isBlank() || report.length > 200_000) null else DiagnosticSession(time, BleReportSanitizer.sanitize(report), item.optString("app_version", "desconhecida"))
        }.let { DiagnosticHistoryOrder.newestFirst(it, 50, DiagnosticSession::time) }
    } catch (_: Exception) { emptyList() }

    fun retention(): Int = prefs.getInt("retention", 20).takeIf { it in listOf(5, 20, 50) } ?: 20

    fun setRetention(limit: Int) {
        require(limit in listOf(5, 20, 50))
        val retained = DiagnosticHistoryOrder.newestFirst(allStored(), limit, DiagnosticSession::time)
        prefs.edit().putInt("retention", limit).apply()
        persist(retained)
    }

    fun save(report: String) {
        val clean = BleReportSanitizer.sanitize(report).take(200_000)
        if (clean.isBlank()) return
        val sessions = DiagnosticHistoryOrder.newestFirst(
            listOf(DiagnosticSession(System.currentTimeMillis(), clean, BuildConfig.VERSION_NAME)) + all(),
            retention(), DiagnosticSession::time)
        persist(sessions)
    }

    /** Imports a validated session without trusting embedded metadata or identifiers. */
    fun importSession(timestamp: Long, version: String, report: String): Boolean {
        if (!DiagnosticImportPolicy.valid(timestamp, version, report, System.currentTimeMillis())) return false
        val clean = BleReportSanitizer.sanitize(report)
        if (clean.isBlank()) return false
        val session = DiagnosticSession(timestamp, clean, version.takeIf { it.isNotBlank() } ?: "desconhecida")
        val existing = all()
        if (session in existing) return false
        val retained = DiagnosticHistoryOrder.newestFirst(listOf(session) + existing, retention(), DiagnosticSession::time)
        if (session !in retained) return false
        persist(retained)
        return true
    }

    /** Deletes one exact stored session, leaving other sessions untouched. */
    fun delete(session: DiagnosticSession): Boolean {
        val sessions = all().toMutableList()
        if (!sessions.remove(session)) return false
        persist(sessions)
        return true
    }

    private fun persist(sessions: List<DiagnosticSession>) {
        val json = JSONArray()
        sessions.forEach {
            json.put(JSONObject().put("time", it.time).put("report", it.report).put("app_version", it.version))
        }
        prefs.edit().putString("sessions", json.toString()).apply()
    }

    fun clear() { prefs.edit().remove("sessions").apply() }
}

data class DiagnosticSession(val time: Long, val report: String, val version: String) {
    fun json(): String = JSONObject().put("schema", 1).put("timestamp_ms", time)
        .put("app_version", version).put("services", JSONArray(GattReportComparison.services(report).sorted()))
        .put("report", report).toString(2)
}
