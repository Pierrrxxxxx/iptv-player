package com.example.iptvplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    @Test
    fun parsesChannelsAndGroupsByCategory() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="1" group-title="Berita",Berita Satu
            https://example.com/berita.m3u8
            #EXTVLCOPT:http-user-agent=Test
            #EXTINF:-1 group-title="Olahraga" tvg-name="Fallback",Olahraga, Pilihan
            http://example.com/olahraga.m3u8
            #EXTINF:-1 group-title="Berita",Berita Dua
            https://example.com/berita-dua.m3u8
            #EXTINF:-1,Channel Tanpa Grup
            https://example.com/lain.m3u8
            """.trimIndent(),
        )

        assertEquals(4, playlist.channelCount)
        assertEquals(listOf("Berita", "Olahraga", M3uParser.DEFAULT_CATEGORY), playlist.groups.map { it.name })
        assertEquals(listOf("Berita Satu", "Berita Dua"), playlist.groups[0].channels.map { it.name })
        assertEquals("Olahraga, Pilihan", playlist.channels[1].name)
        assertEquals("http://example.com/olahraga.m3u8", playlist.channels[1].url)
        assertEquals(listOf(0, 1, 2, 3), playlist.channels.map { it.id })
    }

    @Test
    fun usesExtGrpAndTvgNameFallback() {
        val playlist = M3uParser.parse(
            "\uFEFF#EXTM3U\r\n" +
                "#EXTINF:-1 tvg-name=\"TVRI Nasional\",\r\n" +
                "#EXTGRP:Film\r\n" +
                "https://example.com/tvri.m3u8\r\n" +
                "#EXTINF:-1 group-title=\"Musik\",Musik Hits\r\n" +
                "https://example.com/musik.m3u8\r\n",
        )

        assertEquals(2, playlist.channelCount)
        assertEquals("TVRI Nasional", playlist.channels[0].name)
        assertEquals("Film", playlist.channels[0].category)
        assertEquals("Musik", playlist.channels[1].category)
        assertEquals("https://example.com/musik.m3u8", playlist.channels[1].url)
    }

    @Test
    fun returnsEmptyPlaylistWhenNoExtInfChannelsExist() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            # komentar
            https://example.com/bukan-channel.m3u8
            """.trimIndent(),
        )

        assertTrue(playlist.channels.isEmpty())
        assertTrue(playlist.groups.isEmpty())
    }
    @Test
    fun parsesUserAgentAndRefererFromExtInfAttributesAndVlcOptions() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="TV" user-agent="AttrUA/1.0" referer="https://attr.example/",Channel A
            #EXTVLCOPT:http-user-agent=OptUA/2.0
            #EXTVLCOPT:http-referrer=https://opt.example/
            https://example.com/a.m3u8
            #EXTINF:-1 group-title="TV" http-user-agent="AttrOnlyUA" http-referrer="https://attr-only.example/",Channel B
            https://example.com/b.m3u8
            #EXTINF:-1 group-title="TV" user-agent='SingleUA' referer='https://single.example/',Channel C
            https://example.com/c.m3u8
            """.trimIndent(),
        )

        assertEquals(3, playlist.channelCount)

        val channelA = playlist.channels[0]
        assertEquals("https://example.com/a.m3u8", channelA.url)
        assertEquals("OptUA/2.0", channelA.userAgent)
        assertEquals("https://opt.example/", channelA.referer)

        val channelB = playlist.channels[1]
        assertEquals("AttrOnlyUA", channelB.userAgent)
        assertEquals("https://attr-only.example/", channelB.referer)

        val channelC = playlist.channels[2]
        assertEquals("SingleUA", channelC.userAgent)
        assertEquals("https://single.example/", channelC.referer)
    }

    @Test
    fun parsesHeaderHintsFromPipeSuffixAndKeepsStreamUrlClean() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="TV",Pipe Headers
            https://example.com/live.m3u8|User-Agent=PipeUA/3.0|Referer=https://pipe.example/
            #EXTINF:-1 group-title="TV",Ampersand Headers
            https://example.com/live.ts?token=abc|User-Agent=AmpUA/4.0&Referer=https://amp.example/
            #EXTINF:-1 group-title="TV",Embedded Referrer
            https://example.com/video.mpd|User-Agent=referrer=https://embedded.example/
            #EXTINF:-1 group-title="TV",Plain TS
            https://example.com/plain.ts
            """.trimIndent(),
        )

        assertEquals(4, playlist.channelCount)

        val pipe = playlist.channels[0]
        assertEquals("https://example.com/live.m3u8", pipe.url)
        assertEquals("PipeUA/3.0", pipe.userAgent)
        assertEquals("https://pipe.example/", pipe.referer)

        val ampersand = playlist.channels[1]
        assertEquals("https://example.com/live.ts?token=abc", ampersand.url)
        assertEquals("AmpUA/4.0", ampersand.userAgent)
        assertEquals("https://amp.example/", ampersand.referer)

        val embedded = playlist.channels[2]
        assertEquals("https://example.com/video.mpd", embedded.url)
        assertNull(embedded.userAgent)
        assertEquals("https://embedded.example/", embedded.referer)

        val plain = playlist.channels[3]
        assertEquals("https://example.com/plain.ts", plain.url)
        assertNull(plain.userAgent)
        assertNull(plain.referer)
    }


    @Test
    fun parsesTvgLogoAndFallsBackToNullWhenMissing() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-logo="https://example.com/logo-a.png" group-title="TV",Channel A
            https://example.com/a.m3u8
            #EXTINF:-1 tvg-logo='https://example.com/logo-b.png' group-title="TV",Channel B
            https://example.com/b.m3u8
            #EXTINF:-1 tvg-logo="" tvg-id="x" group-title="TV",Channel C
            https://example.com/c.m3u8
            #EXTINF:-1 group-title="TV",Channel D
            https://example.com/d.m3u8
            """.trimIndent(),
        )

        assertEquals(4, playlist.channelCount)
        assertEquals("https://example.com/logo-a.png", playlist.channels[0].logoUrl)
        assertEquals("https://example.com/logo-b.png", playlist.channels[1].logoUrl)
        assertNull(playlist.channels[2].logoUrl)
        assertNull(playlist.channels[3].logoUrl)
    }

    @Test
    fun parsesWidevineKodiPropsAndLeavesNormalChannelsWithoutDrm() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #KODIPROP:inputstream.adaptive.license_type=com.widevine.alpha
            #KODIPROP:inputstream.adaptive.license_key=https://license.example.com/widevine|Authorization=Bearer dummy-token|User-Agent=TestUA
            #EXTINF:-1 group-title="DRM",Channel Widevine
            https://stream.example.com/drm.mpd
            #EXTINF:-1 group-title="TV",Channel Biasa
            https://stream.example.com/plain.m3u8
            #EXTINF:-1 group-title="DRM",Channel Widevine Kedua
            #KODIPROP:inputstream.adaptive.license_type="com.widevine.alpha"
            #KODIPROP:inputstream.adaptive.license_key="https://license.example.com/wv2|Content-Type=application/octet-stream&X-Test=Ya"
            https://stream.example.com/drm2.mpd
            """.trimIndent(),
        )

        assertEquals(3, playlist.channelCount)

        val drmChannel = playlist.channels[0]
        val drm = drmChannel.drm
        assertTrue(drm != null)
        assertEquals("https://license.example.com/widevine", drm?.licenseUrl)
        assertEquals("com.widevine.alpha", drm?.licenseType)
        assertEquals(
            mapOf("Authorization" to "Bearer dummy-token", "User-Agent" to "TestUA"),
            drm?.headers,
        )
        assertTrue(drm?.isWidevine == true)

        assertNull(playlist.channels[1].drm)

        val secondDrm = playlist.channels[2].drm
        assertEquals("https://license.example.com/wv2", secondDrm?.licenseUrl)
        assertEquals(
            mapOf("Content-Type" to "application/octet-stream", "X-Test" to "Ya"),
            secondDrm?.headers,
        )
        assertEquals("com.widevine.alpha", secondDrm?.licenseType)
    }

    @Test
    fun parsesDrmFromPipeSuffixLikeManualWidevine() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="MNC Group DRM",Galaxy Premium
            https://stream.example.com/galaxy.mpd|license_type=com.widevine.alpha&license_key=https://license.example.com/vision?id=48&type=license&User-Agent=referrer=https://www.visionplus.id/
            """.trimIndent(),
        )

        val channel = playlist.channels.single()
        assertEquals("https://stream.example.com/galaxy.mpd", channel.url)
        assertEquals("https://www.visionplus.id/", channel.referer)
        val drm = channel.drm
        assertTrue(drm != null)
        assertEquals("https://license.example.com/vision?id=48&type=license", drm?.licenseUrl)
        assertEquals("com.widevine.alpha", drm?.licenseType)
        assertTrue(drm?.isWidevine == true)
    }

    @Test
    fun parsesClearKeyFromPipeSuffixAndKodiProps() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="MNC Group DRM",ClearKey Pipe
            https://stream.example.com/a.mpd|license_type=clearkey&license_key=20E9C0C07D8E4123B119FE90DA5BF216:7BE4E50F9C21A5E6BF74FCCC75112805
            #KODIPROP:inputstream.adaptive.license_type=org.w3.clearkey
            #KODIPROP:inputstream.adaptive.license_key=bbd6776791e24e9c8fbd80aa5abe414f:a5f3ed802fca90a44eb86fc308f05aa2,fc52f523711a41ebace85c0d2924de0e:c7a212d3f79004c3b9a5291c7d0e3145
            #EXTINF:-1 group-title="MNC Group DRM",ClearKey Kodi
            https://stream.example.com/b.mpd
            """.trimIndent(),
        )

        val pipeDrm = playlist.channels[0].drm
        assertTrue(pipeDrm != null)
        assertEquals("clearkey", pipeDrm?.licenseType)
        assertEquals(
            "20e9c0c07d8e4123b119fe90da5bf216:7be4e50f9c21a5e6bf74fccc75112805",
            pipeDrm?.clearKey,
        )
        assertTrue(pipeDrm?.isClearKey == true)
        assertTrue(pipeDrm?.isWidevine == false)

        val kodiDrm = playlist.channels[1].drm
        assertTrue(kodiDrm != null)
        assertEquals("org.w3.clearkey", kodiDrm?.licenseType)
        assertEquals(
            "bbd6776791e24e9c8fbd80aa5abe414f:a5f3ed802fca90a44eb86fc308f05aa2," +
                "fc52f523711a41ebace85c0d2924de0e:c7a212d3f79004c3b9a5291c7d0e3145",
            kodiDrm?.clearKey,
        )
        assertTrue(kodiDrm?.isClearKey == true)
    }

    @Test
    fun nonWidevineLicenseTypeIsNotTreatedAsWidevine() {
        val playlist = M3uParser.parse(
            """
            #EXTM3U
            #KODIPROP:inputstream.adaptive.license_type=org.w3.clearkey
            #KODIPROP:inputstream.adaptive.license_key=https://license.example.com/clearkey
            #EXTINF:-1 group-title="TV",Channel ClearKey
            https://stream.example.com/clear.mpd
            """.trimIndent(),
        )

        val drm = playlist.channels.single().drm
        assertTrue(drm != null)
        assertEquals("org.w3.clearkey", drm?.licenseType)
        assertTrue(drm?.isWidevine == false)
    }
}
