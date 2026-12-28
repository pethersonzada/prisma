package br.com.xwatch.xs1

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import android.provider.Settings

data class AppRelease(val tag: String, val notes: String, val assetId: Long, val digest: String, val size: Long)

object AppUpdater {
    private const val API = "https://api.github.com/repos/pethersonzada/xwatch-xs1"

    private fun request(url: String, token: String, accept: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }

    private fun version(tag: String): List<Int>? {
        val match = Regex("^v(\\d+)\\.(\\d+)\\.(\\d+)(?:-beta\\.(\\d+))?$").matchEntire(tag) ?: return null
        return (1..4).map { match.groupValues[it].toIntOrNull() ?: if (it == 4) Int.MAX_VALUE else 0 }
    }

    fun latest(token: String, experimental: Boolean): AppRelease? {
        val conn = request("$API/releases?per_page=100", token, "application/vnd.github+json")
        val body = try {
            if (conn.responseCode != 200) error("GitHub retornou HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
        val releases = JSONArray(body)
        return (0 until releases.length()).map { releases.getJSONObject(it) }
            .filter { !it.optBoolean("draft") && it.optBoolean("prerelease") == experimental }
            .filter { version(it.optString("tag_name")) != null }
            .sortedWith { a, b ->
                val x = version(a.optString("tag_name"))!!
                val y = version(b.optString("tag_name"))!!
                (0..3).firstNotNullOfOrNull { i -> y[i].compareTo(x[i]).takeIf { it != 0 } } ?: 0
            }
            .firstNotNullOfOrNull { release ->
                val assets = release.optJSONArray("assets") ?: JSONArray()
                (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    ?.let { asset ->
                        AppRelease(release.optString("tag_name"), release.optString("body"),
                            asset.getLong("id"), asset.optString("digest"), asset.optLong("size"))
                    }
            }
    }

    fun isNewer(tag: String): Boolean {
        val remote = version(tag) ?: return false
        val current = version("v${BuildConfig.VERSION_NAME}") ?: return false
        return (0..3).firstNotNullOfOrNull { i ->
            (remote[i] - current[i]).takeIf { it != 0 }
        }?.let { it > 0 } ?: false
    }

    fun download(context: Context, token: String, release: AppRelease, progress: (Long, Long) -> Unit): Uri {
        val expected = release.digest.removePrefix("sha256:").lowercase()
        require(release.digest.startsWith("sha256:") && expected.matches(Regex("[a-f0-9]{64}"))) {
            "Release sem checksum SHA-256 verificável"
        }
        val target = File(context.cacheDir, "atualizacao-xs1.apk")
        val initial = request("$API/releases/assets/${release.assetId}", token, "application/octet-stream")
        initial.instanceFollowRedirects = false
        val status = initial.responseCode
        val conn = if (status in 300..399) {
            val destination = URL(initial.getHeaderField("Location") ?: error("Redirecionamento sem destino"))
            require(destination.protocol == "https" &&
                (destination.host == "github.com" || destination.host.endsWith(".githubusercontent.com"))) {
                "Redirecionamento de download não autorizado"
            }
            initial.disconnect()
            (destination.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = false
            }
        } else initial
        try {
            require(conn.responseCode == 200) { "Download retornou HTTP ${conn.responseCode}" }
            val digest = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        bytes += n
                        progress(bytes, release.size)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            require(actual == expected && (release.size <= 0 || bytes == release.size)) {
                "Arquivo inválido: checksum ou tamanho divergente"
            }
            return FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.provider", target)
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally { conn.disconnect() }
    }

    fun install(context: Context, uri: Uri) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            throw IllegalStateException("Autorize a instalação e tente novamente.")
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
