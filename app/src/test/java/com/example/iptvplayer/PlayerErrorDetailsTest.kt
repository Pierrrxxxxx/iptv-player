package com.example.iptvplayer

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerErrorDetailsTest {

    @Test
    fun errorDetailsOnlyExposeHostAndNeverFullUrls() {
        val channelUrl = "https://stream.example.com/live/channel.m3u8?token=rahasia"
        val rootCause = IOException(
            "Tidak bisa terhubung ke https://cdn.example.com/private/path.m3u8?token=rahasia",
        )

        val details = buildPlayerErrorDetails(
            errorCodeName = "ERROR_CODE_IO_BAD_HTTP_STATUS",
            causes = listOf(IllegalStateException("wrapper", rootCause)),
            url = channelUrl,
        )

        assertEquals("ERROR_CODE_IO_BAD_HTTP_STATUS", details.errorCodeName)
        assertEquals("stream.example.com", details.host)
        assertTrue(details.cause.contains("IOException"))
        assertTrue(details.cause.contains("cdn.example.com"))
        assertFalse(details.cause.contains("https://"))
        assertFalse(details.cause.contains("rahasia"))
        assertFalse(details.cause.contains("/private/path"))
    }

    @Test
    fun sanitizesUrlsAndReturnsDashForUnparseableHost() {
        assertEquals(
            "gagal ke stream.example.com",
            sanitizeErrorText("gagal ke https://stream.example.com/live.m3u8?token=abc"),
        )
        assertEquals("-", extractHost("bukan url"))
        assertEquals("127.0.0.1", extractHost("http://127.0.0.1:8765/playlist.m3u"))
    }
}
