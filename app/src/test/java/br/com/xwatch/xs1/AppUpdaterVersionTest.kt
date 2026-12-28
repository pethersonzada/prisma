package br.com.xwatch.xs1

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterVersionTest {
    @Test fun newerBetaIsRecognized() {
        assertTrue(AppUpdater.isNewer("v0.1.0-beta.2"))
    }

    @Test fun installedVersionIsNotAnUpdate() {
        assertFalse(AppUpdater.isNewer("v0.1.0-beta.1"))
    }

    @Test fun olderBetaIsRejected() {
        assertFalse(AppUpdater.isNewer("v0.1.0-beta.0"))
    }

    @Test fun stableVersionIsNewerThanBeta() {
        assertTrue(AppUpdater.isNewer("v0.1.0"))
    }

    @Test fun malformedVersionIsRejected() {
        assertFalse(AppUpdater.isNewer("not-a-version"))
    }
}
