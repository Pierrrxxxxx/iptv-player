package com.example.iptvplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrmConfigTest {

    @Test
    fun parsesKodiLicenseKeyWithHeadersAfterPipe() {
        val parsed = parseKodiLicenseKey(
            "https://license.example.com/widevine|Authorization=Bearer dummy|X-Test: Ya",
        )
        assertNotNull(parsed)
        assertEquals("https://license.example.com/widevine", parsed?.licenseUrl)
        assertEquals(
            mapOf("Authorization" to "Bearer dummy", "X-Test" to "Ya"),
            parsed?.headers,
        )
    }

    @Test
    fun rejectsInvalidLicenseUrls() {
        assertNull(parseKodiLicenseKey("bukan-url|Header=Value"))
        assertNull(parseKodiLicenseKey("file:///license|Header=Value"))
        assertFalse(isSupportedLicenseUrl("javascript:alert(1)"))
        assertTrue(isSupportedLicenseUrl("http://license.example.com"))
        assertTrue(isSupportedLicenseUrl("https://license.example.com"))
    }

    @Test
    fun parsesManualHeadersAndRejectsInvalidFormat() {
        assertEquals(
            mapOf("Authorization" to "Bearer dummy", "User-Agent" to "TestUA"),
            parseDrmHeadersText("Authorization: Bearer dummy | User-Agent=TestUA"),
        )
        assertEquals(emptyMap<String, String>(), parseDrmHeadersText("  "))
        assertNull(parseDrmHeadersText("TanpaPemisah"))
        assertNull(parseDrmHeadersText("Authorization: Bearer dummy | rusak"))
        assertEquals(
            "Authorization: Bearer dummy | User-Agent: TestUA",
            formatDrmHeaders(mapOf("Authorization" to "Bearer dummy", "User-Agent" to "TestUA")),
        )
    }

    @Test
    fun drmOverridesJsonRoundTripKeepsHeaders() {
        val overrides = mapOf(
            "channel-key-1" to ChannelDrmOverride(
                licenseUrl = "https://license.example.com/widevine",
                headers = mapOf("Authorization" to "Bearer dummy", "User-Agent" to "TestUA"),
            ),
        )
        val json = encodeDrmOverridesJson(overrides)
        val parsed = parseDrmOverridesJson(json)
        assertEquals(overrides, parsed)
    }

    @Test
    fun drmOverridesJsonIgnoresInvalidEntries() {
        val parsed = parseDrmOverridesJson(
            """
            {
              "bad": {"license_url": "file:///license", "headers": {}},
              "ok": {"license_url": "https://license.example.com/wv", "headers": {"X-Test": "Ya"}}
            }
            """.trimIndent(),
        )
        assertEquals(setOf("ok"), parsed.keys)
        assertEquals("https://license.example.com/wv", parsed["ok"]?.licenseUrl)
        assertEquals(mapOf("X-Test" to "Ya"), parsed["ok"]?.headers)
        assertTrue(parseDrmOverridesJson("bukan json").isEmpty())
    }

    @Test
    fun formatsWidevineSupportLevels() {
        assertEquals("Tidak didukung", formatWidevineSupport(false, null))
        assertEquals("L1 (didukung)", formatWidevineSupport(true, "L1"))
        assertEquals("L3 (didukung)", formatWidevineSupport(true, "l3"))
        assertEquals("Didukung (level tidak diketahui)", formatWidevineSupport(true, ""))
        assertEquals("Didukung (L2)", formatWidevineSupport(true, "L2"))
    }
}
