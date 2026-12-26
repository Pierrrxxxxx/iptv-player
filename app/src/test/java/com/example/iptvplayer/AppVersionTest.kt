package com.example.iptvplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun comparesReleaseTagsIncludingPrerelease() {
        assertTrue(isRemoteVersionNewer("0.2.0-alpha", "v0.3.0-alpha"))
        assertTrue(isRemoteVersionNewer("0.3.0-alpha", "v0.3.0-beta"))
        assertTrue(isRemoteVersionNewer("0.3.0-beta", "v0.3.0"))
        assertTrue(isRemoteVersionNewer("0.3.0", "v0.3.1"))
        assertFalse(isRemoteVersionNewer("0.3.0-alpha", "v0.3.0-alpha"))
        assertFalse(isRemoteVersionNewer("0.3.0-beta", "v0.3.0-alpha"))
        assertFalse(isRemoteVersionNewer("0.4.0", "v0.3.9"))
    }
}
