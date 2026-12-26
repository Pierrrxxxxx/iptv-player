package com.example.iptvplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoResolutionTest {

    @Test
    fun formatsCommonVideoResolutions() {
        assertEquals("1920x1080 · FHD", formatVideoResolution(1920, 1080))
        assertEquals("3840x2160 · 4K", formatVideoResolution(3840, 2160))
        assertEquals("1280x720 · HD", formatVideoResolution(1280, 720))
        assertEquals("854x480 · SD", formatVideoResolution(854, 480))
    }

    @Test
    fun returnsNullForUnknownSize() {
        assertNull(formatVideoResolution(0, 0))
        assertNull(formatVideoResolution(-1, 1080))
    }
}
