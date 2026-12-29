package br.com.xwatch.xs1

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

class AppUpdaterVersionTest {
    @Test fun validatesReleaseMetadataBeforeNetworkAccess() {
        val valid = AppRelease("v2.0.0", "", 10L, "sha256:" + "a".repeat(64), 1024L)
        assertTrue(AppUpdater.validReleaseMetadata(valid, "v1.0.0"))
        assertFalse(AppUpdater.validReleaseMetadata(valid.copy(assetId = 0L), "v1.0.0"))
        assertFalse(AppUpdater.validReleaseMetadata(valid.copy(size = 0L), "v1.0.0"))
        assertFalse(AppUpdater.validReleaseMetadata(valid.copy(digest = "sha256:broken"), "v1.0.0"))
        assertFalse(AppUpdater.validReleaseMetadata(valid, "v2.0.0"))
        assertFalse(AppUpdater.validReleaseMetadata(valid, "v3.0.0"))
    }

    @Test fun skipsMalformedAndOlderReleaseAssets() {
        fun asset(id: Long, digest: String, size: Long) = JSONObject()
            .put("name", "xwatch.apk").put("id", id).put("digest", digest).put("size", size)
        fun release(tag: String, asset: JSONObject) = JSONObject()
            .put("tag_name", tag).put("draft", false).put("prerelease", false)
            .put("assets", JSONArray().put(asset))
        val releases = JSONArray()
            .put(release("v4.0.0", asset(1, "sha256:invalid", 1024)))
            .put(release("v3.0.0", asset(2, "sha256:" + "a".repeat(64), 1024)))
            .put(release("v2.0.0", asset(3, "sha256:" + "b".repeat(64), 1024)))
        assertTrue(AppUpdater.selectValidRelease(releases, false, "v2.0.0")?.tag == "v3.0.0")
        assertTrue(AppUpdater.selectValidRelease(releases, false, "v3.0.0") == null)
    }

    @Test fun newerBetaIsRecognized() {
        assertTrue(AppUpdater.isNewer("v0.1.0-beta.2", "v0.1.0-beta.1"))
    }

    @Test fun installedVersionIsNotAnUpdate() {
        assertFalse(AppUpdater.isNewer("v0.1.0-beta.1", "v0.1.0-beta.1"))
    }

    @Test fun olderBetaIsRejected() {
        assertFalse(AppUpdater.isNewer("v0.1.0-beta.0", "v0.1.0-beta.1"))
    }

    @Test fun stableVersionIsNewerThanBeta() {
        assertTrue(AppUpdater.isNewer("v0.1.0", "v0.1.0-beta.1"))
    }

    @Test fun releaseChannelsEnforcePublishedVersions() {
        assertTrue(AppUpdater.acceptsRelease("v0.1.0", false, false, false))
        assertFalse(AppUpdater.acceptsRelease("v0.1.0-beta.1", true, false, false))
        assertTrue(AppUpdater.acceptsRelease("v0.1.0-beta.1", true, false, true))
        assertTrue(AppUpdater.acceptsRelease("v0.1.0", false, false, true))
        assertFalse(AppUpdater.acceptsRelease("v0.1.0", false, true, true))
        assertFalse(AppUpdater.acceptsRelease("v0.1.0-beta.1", false, false, true))
        assertFalse(AppUpdater.acceptsRelease("v0.1.0", true, false, true))
        assertFalse(AppUpdater.acceptsRelease("v1.0", false, false, true))
    }

    @Test fun malformedVersionIsRejected() {
        assertFalse(AppUpdater.isNewer("not-a-version", "v0.1.0-beta.1"))
    }
    @Test fun rejectsVersionsWithLeadingZeros() {
        assertFalse(AppUpdater.acceptsRelease("v01.2.3", false, false, true))
        assertFalse(AppUpdater.acceptsRelease("v1.2.3-beta.01", true, false, true))
        assertTrue(AppUpdater.acceptsRelease("v0.1.0-beta.0", true, false, true))
    }

    @Test fun onlyAcceptsSecureDownloadDestinations() {
        assertTrue(AppUpdater.isAllowedDownloadUrl(URL("https://objects.githubusercontent.com/file")))
        assertFalse(AppUpdater.isAllowedDownloadUrl(URL("http://objects.githubusercontent.com/file")))
        assertFalse(AppUpdater.isAllowedDownloadUrl(URL("https://githubusercontent.com.evil.example/file")))
        assertFalse(AppUpdater.isAllowedDownloadUrl(URL("https://github.com:8443/file")))
        assertFalse(AppUpdater.isAllowedDownloadUrl(URL("https://user@github.com/file")))
        assertFalse(AppUpdater.isAllowedDownloadUrl(URL("https://evil.githubusercontent.com/file")))
        assertTrue(AppUpdater.isAllowedDownloadUrl(URL("https://release-assets.githubusercontent.com/file")))
    }
    private fun beta(number: Int, code: Int, draft: Boolean = false) = JSONObject()
        .put("tag_name", "v0.1.0-beta.$number").put("prerelease", true).put("draft", draft)
        .put("body", "APK assinado (versionCode $code).")
        .put("assets", JSONArray().put(JSONObject().put("name", "xwatch.apk")
            .put("id", number).put("digest", "sha256:" + "a".repeat(64)).put("size", 1024)))

    @Test fun findsLatestPrereleaseRegardlessOfApiOrder() {
        val releases = JSONArray().put(beta(9, 11)).put(beta(11, 13))
            .put(beta(12, 14, draft = true)).put(beta(10, 12))
        val chosen = AppUpdater.selectAvailableRelease(releases, true, "v0.1.0-beta.9", 11)
        org.junit.Assert.assertEquals("v0.1.0-beta.11", chosen?.tag)
        org.junit.Assert.assertEquals(13L, chosen?.versionCode)
        org.junit.Assert.assertNull(AppUpdater.selectAvailableRelease(releases, false, "v0.1.0-beta.9", 11))
        org.junit.Assert.assertNull(AppUpdater.selectAvailableRelease(releases, true, "v0.1.0-beta.11", 13))
    }

    @Test fun distinguishesInvalidNewReleaseFromNoUpdates() {
        val releases = JSONArray().put(beta(11, 12))
        val error = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            AppUpdater.selectAvailableRelease(releases, true, "v0.1.0-beta.10", 12)
        }
        assertTrue(error.message.orEmpty().contains("versionCode"))
    }

    private class ReleaseConnection(private val status: Int, private val body: String = "[]") :
        java.net.HttpURLConnection(URL("https://api.github.com/releases")) {
        var closed = false
        override fun connect() {}
        override fun usingProxy() = false
        override fun disconnect() { closed = true }
        override fun getResponseCode() = status
        override fun getInputStream() = body.byteInputStream()
    }

    @Test fun disablesHttpCacheAndDistinguishesHttpErrors() {
        val success = ReleaseConnection(200)
        org.junit.Assert.assertEquals(0, AppUpdater.readReleasePage(success).length())
        assertFalse(success.useCaches)
        assertTrue(success.getRequestProperty("Cache-Control").contains("no-cache"))
        org.junit.Assert.assertEquals("no-cache", success.getRequestProperty("Pragma"))
        assertTrue(success.closed)
        for (status in listOf(304, 403, 429, 500)) {
            val failure = ReleaseConnection(status)
            val error = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
                AppUpdater.readReleasePage(failure)
            }
            assertTrue(error.message.orEmpty().contains("HTTP $status"))
            assertTrue(failure.closed)
        }
        val invalid = ReleaseConnection(200, "not JSON")
        org.junit.Assert.assertThrows(org.json.JSONException::class.java) { AppUpdater.readReleasePage(invalid) }
        assertTrue(invalid.closed)
    }
}
