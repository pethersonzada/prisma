package br.com.xwatch.xs1

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import android.provider.Settings

data class AppRelease(val tag: String, val notes: String, val assetId: Long, val digest: String, val size: Long, val versionCode: Long? = null)

object AppUpdater {
    private const val API = "https://api.github.com/repos/pethersonzada/xwatch-xs1"

    private fun request(url: String, accept: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = false
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }

    private data class Version(val major: Int, val minor: Int, val patch: Int, val beta: Int?) : Comparable<Version> {
        override fun compareTo(other: Version): Int {
            for ((a, b) in listOf(major to other.major, minor to other.minor, patch to other.patch)) {
                val comparison = a.compareTo(b)
                if (comparison != 0) return comparison
            }
            if (beta == null && other.beta != null) return 1
            if (beta != null && other.beta == null) return -1
            return (beta ?: 0).compareTo(other.beta ?: 0)
        }
    }

    private fun version(tag: String): Version? {
        val match = Regex("""^v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-beta\.(0|[1-9]\d*))?$""").matchEntire(tag) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].toIntOrNull() ?: return null
        val beta = match.groupValues[4].takeIf { it.isNotEmpty() }?.toIntOrNull()
        if (match.groupValues[4].isNotEmpty() && beta == null) return null
        return Version(major, minor, patch, beta)
    }

    internal fun acceptsRelease(tag: String, prerelease: Boolean, draft: Boolean, experimental: Boolean): Boolean {
        val parsed = version(tag) ?: return false
        return !draft && (experimental || !prerelease) && (parsed.beta != null) == prerelease
    }

    internal fun readReleasePage(conn: HttpURLConnection): JSONArray {
        try {
            conn.useCaches = false
            conn.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
            conn.setRequestProperty("Pragma", "no-cache")
            conn.setRequestProperty("User-Agent", "XWatch-XS1")
            val status = conn.responseCode
            check(status == 200) { "GitHub retornou HTTP $status" }
            return JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }

    fun latest(experimental: Boolean): AppRelease? {
        val releases = JSONArray()
        for (page in 1..10) {
            val batch = readReleasePage(request("$API/releases?per_page=100&page=$page", "application/vnd.github+json"))
            for (i in 0 until batch.length()) releases.put(batch.get(i))
            if (batch.length() < 100) {
                return selectAvailableRelease(releases, experimental, "v${BuildConfig.VERSION_NAME}", BuildConfig.VERSION_CODE.toLong())
            }
        }
        error("Listagem de releases incompleta após 10 páginas")
    }

    internal fun selectAvailableRelease(releases: JSONArray, experimental: Boolean, installedTag: String, installedCode: Long): AppRelease? {
        val selected = selectValidRelease(releases, experimental, installedTag, installedCode)
        val newerPublished = (0 until releases.length()).mapNotNull { releases.optJSONObject(it) }
            .filter { acceptsRelease(it.optString("tag_name"), it.optBoolean("prerelease"), it.optBoolean("draft"), experimental) }
            .map { it.optString("tag_name") }
            .filter { isNewer(it, installedTag) }
            .maxByOrNull { version(it)!! }
        check(newerPublished == null || selected?.tag == newerPublished) {
            "Release $newerPublished sem APK verificável ou com versionCode incompatível"
        }
        return selected
    }

    private fun publishedCode(notes: String): Long? {
        // Metadado do workflow de publicação, confirmado novamente no APK.
        val match = Regex("""\(versionCode ([0-9]+)\)""").find(notes) ?: return null
        return match.groupValues[1].toLongOrNull() ?: 0L
    }

    internal fun selectValidRelease(releases: JSONArray, experimental: Boolean, installedTag: String, installedCode: Long? = null): AppRelease? =
        (0 until releases.length()).mapNotNull { releases.optJSONObject(it) }
            .filter { acceptsRelease(it.optString("tag_name"), it.optBoolean("prerelease"), it.optBoolean("draft"), experimental) }
            .sortedWith { a, b ->
                version(b.optString("tag_name"))!!.compareTo(version(a.optString("tag_name"))!!)
            }
            .firstNotNullOfOrNull { release ->
                val assets = release.optJSONArray("assets") ?: JSONArray()
                (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
                    .filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    .map { asset ->
                        AppRelease(release.optString("tag_name"), release.optString("body"),
                            asset.optLong("id"), asset.optString("digest"), asset.optLong("size"), publishedCode(release.optString("body")))
                    }
                    .firstOrNull { validReleaseMetadata(it, installedTag, installedCode) }
            }

    fun isNewer(tag: String, installedTag: String = "v${BuildConfig.VERSION_NAME}"): Boolean {
        val remote = version(tag) ?: return false
        val current = version(installedTag) ?: return false
        return remote > current
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(context: Context, apk: File, release: AppRelease) {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
                    else PackageManager.GET_SIGNATURES
        val archive = manager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: error("APK inválido ou ilegível")
        val installed = manager.getPackageInfo(context.packageName, flags)
        require(archive.packageName == context.packageName) { "O pacote do APK é diferente do aplicativo instalado" }
        require("v${archive.versionName}" == release.tag) { "A versão do APK não corresponde à release" }
        fun code(info: PackageInfo): Long =
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        require(code(archive) > code(installed)) { "O APK não possui versionCode superior ao instalado" }
        require(release.versionCode == null || code(archive) == release.versionCode) { "versionCode do APK diverge da release" }
        fun signers(info: PackageInfo): Set<String> {
            val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
                             else info.signatures
            return signatures?.map { signature ->
                MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }?.toSet() ?: emptySet()
        }
        val installedSigners = signers(installed)
        require(installedSigners.isNotEmpty() && installedSigners == signers(archive)) {
            "A assinatura do APK não corresponde à versão instalada"
        }
    }

    internal fun isAllowedDownloadUrl(url: URL): Boolean =
        url.protocol == "https" &&
            (url.host == "github.com" || url.host == "objects.githubusercontent.com" || url.host == "release-assets.githubusercontent.com") &&
            (url.port == -1 || url.port == 443) && url.userInfo == null

    internal fun validReleaseMetadata(release: AppRelease, installedTag: String, installedCode: Long? = null): Boolean =
        isNewer(release.tag, installedTag) && release.assetId > 0 &&
            (release.versionCode == null || (release.versionCode in 1..2_100_000_000L && (installedCode == null || release.versionCode > installedCode))) &&
            release.size in 1..200_000_000L &&
            release.digest.startsWith("sha256:") &&
            release.digest.removePrefix("sha256:").matches(Regex("[a-fA-F0-9]{64}"))

    fun download(context: Context, release: AppRelease, progress: (Long, Long) -> Unit): Uri {
        require(validReleaseMetadata(release, "v${BuildConfig.VERSION_NAME}", BuildConfig.VERSION_CODE.toLong())) { "Metadados de atualização inválidos ou versão antiga" }
        val expected = release.digest.removePrefix("sha256:").lowercase()
        require(release.digest.startsWith("sha256:") && expected.matches(Regex("[a-f0-9]{64}"))) {
            "Release sem checksum SHA-256 verificável"
        }
        require(release.size in 1..200_000_000L) { "Tamanho de APK inválido" }
        val target = File(context.cacheDir, "atualizacao-xs1.apk")
        if (target.exists() && !target.delete()) error("Não foi possível limpar o APK anterior")
        require(release.assetId > 0) { "Identificador de APK inválido" }
        val initial = request("$API/releases/assets/${release.assetId}", "application/octet-stream")
        initial.instanceFollowRedirects = false
        val status = initial.responseCode
        val conn = if (status in 300..399) {
            val destination = try {
                val url = URL(initial.getHeaderField("Location") ?: error("Redirecionamento sem destino"))
                require(isAllowedDownloadUrl(url)) {
                    "Redirecionamento de download não autorizado"
                }
                url
            } finally { initial.disconnect() }
            (destination.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = false
            }
        } else initial
        try {
            require(conn.responseCode == 200) { "Download retornou HTTP ${conn.responseCode}" }
            val announcedSize = conn.contentLengthLong
            require(announcedSize <= 0 || announcedSize == release.size) { "Tamanho anunciado do APK diverge da release" }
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
                        require(bytes <= release.size) { "Download maior que o tamanho informado" }
                        progress(bytes, release.size)
                    }
                }
            }
            require(bytes > 0) { "O APK recebido está vazio" }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            require(actual == expected && (release.size <= 0 || bytes == release.size)) {
                "Arquivo inválido: checksum ou tamanho divergente"
            }
            verifyApk(context, target, release)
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

