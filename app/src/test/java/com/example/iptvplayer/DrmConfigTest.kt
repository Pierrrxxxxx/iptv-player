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
    fun parsesLocalClearKeyPairsAndRejectsMalformedKeys() {
        val parsed = parseKodiLicenseKey(
            "20e9c0c07d8e4123b119fe90da5bf216:7be4e50f9c21a5e6bf74fccc75112805|X-Test=Ya",
        )
        assertNotNull(parsed)
        assertEquals("", parsed?.licenseUrl)
        assertEquals(
            "20e9c0c07d8e4123b119fe90da5bf216:7be4e50f9c21a5e6bf74fccc75112805",
            parsed?.clearKey,
        )
        assertEquals(mapOf("X-Test" to "Ya"), parsed?.headers)
        assertNull(parseKodiLicenseKey("bukan-kunci"))
        assertNull(parseKodiLicenseKey("20e9c0c0:7be4e50f"))
        assertNotNull(
            parseKodiLicenseKey(
                "20E9C0C07D8E4123B119FE90DA5BF216:7BE4E50F9C21A5E6BF74FCCC75112805," +
                    "fc52f523711a41ebace85c0d2924de0e:c7a212d3f79004c3b9a5291c7d0e3145",
            ),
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

    @Test
    fun parsesClearKeyWithInlineAmpersandHeaders() {
        val parsed = parseKodiLicenseKey(
            "DE9B995D2ABA32BAE1C5DBE38A46F2D9:a2d94fdff16e9c332164a73f8b170bd3" +
                "&User-Agent=Mozilla/5.0 (Linux) | Referer=https://stream.example/",
        )
        assertNotNull(parsed)
        assertEquals("", parsed?.licenseUrl)
        assertEquals(
            "de9b995d2aba32bae1c5dbe38a46f2d9:a2d94fdff16e9c332164a73f8b170bd3",
            parsed?.clearKey,
        )
        assertEquals(
            mapOf(
                "User-Agent" to "Mozilla/5.0 (Linux)",
                "Referer" to "https://stream.example/",
            ),
            parsed?.headers,
        )
    }

    @Test
    fun keepsQueryAmpersandsInsideLicenseUrl() {
        val parsed = parseKodiLicenseKey(
            "https://vision.example.id/license?id=157&type=drm&token=KITKATTV|Authorization=Bearer dummy",
        )
        assertNotNull(parsed)
        assertEquals("https://vision.example.id/license?id=157&type=drm&token=KITKATTV", parsed?.licenseUrl)
        assertNull(parsed?.clearKey)
        assertEquals(mapOf("Authorization" to "Bearer dummy"), parsed?.headers)
    }

    @Test
    fun parsesStreamHeadersPipeAndAmpersandFormats() {
        val piped = parseStreamHeaders(
            "Referer=https://www.dens.tv/|referrer=https://www.dens.tv/|" +
                "Origin=https://www.dens.tv|User-Agent=Mozilla/5.0 (Windows NT 10.0; Win64; x64)|" +
                "user-agent=Mozilla/5.0 Dummy",
        )
        assertEquals(
            mapOf(
                "Referer" to "https://www.dens.tv/",
                "Origin" to "https://www.dens.tv",
                "User-Agent" to "Mozilla/5.0 Dummy",
            ),
            piped,
        )

        val ampersand = parseStreamHeaders(
            "User-Agent=Mozilla/5.0&Origin=https://www.cubmu.com&Referer=https://www.cubmu.com/",
        )
        assertEquals(
            mapOf(
                "User-Agent" to "Mozilla/5.0",
                "Origin" to "https://www.cubmu.com",
                "Referer" to "https://www.cubmu.com/",
            ),
            ampersand,
        )
        assertTrue(parseStreamHeaders("Referer=").isEmpty())
        assertEquals(
            mapOf("userSessionToken" to "abc.def.ghi"),
            parseStreamHeaders("userSessionToken=abc.def.ghi"),
        )
    }

    @Test
    fun parsesExthttpJsonHeadersCaseInsensitively() {
        val headers = parseExthttpHeaders(
            """{"Referer": "https://stream.example/", "referrer": "https://stream.example/", "user-agent": "UA/1.0"}""",
        )
        assertEquals(
            mapOf("Referer" to "https://stream.example/", "User-Agent" to "UA/1.0"),
            headers,
        )
        assertEquals(emptyMap<String, String>(), parseExthttpHeaders("bukan json"))
        assertEquals(emptyMap<String, String>(), parseExthttpHeaders("""{"Referer": ""}"""))
    }

    @Test
    fun clearKeyOverrideRoundTripsAndMapsToClearKeyDrm() {
        val override = ChannelDrmOverride(
            licenseUrl = "",
            headers = mapOf("Referer" to "https://stream.example/"),
            clearKey = "20e9c0c07d8e4123b119fe90da5bf216:7be4e50f9c21a5e6bf74fccc75112805",
        )
        val parsed = parseDrmOverridesJson(encodeDrmOverridesJson(mapOf("channel-key" to override)))
        assertEquals(override, parsed["channel-key"])

        val drm = parsed.getValue("channel-key").toChannelDrm()
        assertEquals("clearkey", drm.licenseType)
        assertTrue(drm.isClearKey)
        assertFalse(drm.isWidevine)
        assertEquals(override.clearKey, drm.clearKey)
    }

    @Test
    fun legacyWidevineOverrideJsonStillParses() {
        val parsed = parseDrmOverridesJson(
            """{"key-1": {"license_url": "https://license.example.com/wv", "headers": {"X-Test": "Ya"}}}""",
        )
        val override = parsed.getValue("key-1")
        assertFalse(override.isClearKey)
        assertEquals("https://license.example.com/wv", override.licenseUrl)
        assertEquals("", override.clearKey.orEmpty())
        val drm = override.toChannelDrm()
        assertEquals("com.widevine.alpha", drm.licenseType)
        assertTrue(drm.isWidevine)
        assertNull(drm.clearKey)
    }
}
