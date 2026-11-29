package com.deang.photoguesser.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdaterTest {
    @Test fun comparesSemanticVersions() {
        assertTrue(GitHubUpdater.isNewer("v1.1", "1.0"))
        assertTrue(GitHubUpdater.isNewer("1.0.1", "1.0"))
        assertTrue(GitHubUpdater.isNewer("v2.0.0", "1.9.9"))
        assertFalse(GitHubUpdater.isNewer("v1.0", "1.0"))
        assertFalse(GitHubUpdater.isNewer("1.0.0", "1.0"))
        assertFalse(GitHubUpdater.isNewer("0.9.5", "1.0"))
    }
}
