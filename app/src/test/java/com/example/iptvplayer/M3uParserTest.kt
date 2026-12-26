package com.example.iptvplayer

import org.junit.Assert.assertEquals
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
}
