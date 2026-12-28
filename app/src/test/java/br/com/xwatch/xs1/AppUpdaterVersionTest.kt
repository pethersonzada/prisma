package br.com.xwatch.xs1

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class AppUpdaterVersionTest {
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
}
