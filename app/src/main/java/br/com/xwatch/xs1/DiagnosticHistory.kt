package br.com.xwatch.xs1

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Stores only sanitized diagnostic text in app-private preferences. */
class DiagnosticHistory(context: Context) {
    private val prefs = context.getSharedPreferences("diagnosticos", Context.MODE_PRIVATE)

    fun all(): List<DiagnosticSession> = try {
        val array = JSONArray(prefs.getString("sessions", "[]"))
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val time = item.optLong("time", 0)
            val report = item.optString("report", "")
            if (time <= 0 || report.isBlank()) null else DiagnosticSession(time, report, item.optString("app_version", "desconhecida"))
        }
    } catch (_: Exception) { emptyList() }

    fun save(report: String) {
        val clean = BleReportSanitizer.sanitize(report).take(200_000)
        if (clean.isBlank()) return
        val sessions = (listOf(DiagnosticSession(System.currentTimeMillis(), clean, BuildConfig.VERSION_NAME)) + all()).take(20)
        val json = JSONArray()
        sessions.forEach { json.put(JSONObject().put("time", it.time).put("report", it.report).put("app_version", it.version)) }
        prefs.edit().putString("sessions", json.toString()).apply()
    }

    fun clear() { prefs.edit().remove("sessions").apply() }
}

data class DiagnosticSession(val time: Long, val report: String, val version: String) {
    fun json(): String = JSONObject().put("schema", 1).put("timestamp_ms", time)
        .put("app_version", version).put("services", JSONArray(GattReportComparison.services(report).sorted()))
        .put("report", report).toString(2)
}
