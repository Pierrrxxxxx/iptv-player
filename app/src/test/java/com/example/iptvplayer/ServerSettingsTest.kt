package com.example.iptvplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerSettingsTest {
    @Test
    fun serverUrlMustBeHttps() {
        assertNull(validateServerUrl("https://iptv.example.go.altare.global/"))
        assertEquals("https://iptv.example.go.altare.global", normalizeServerUrl("https://iptv.example.go.altare.global/"))
        assertNotNull(validateServerUrl("http://iptv.example.com"))
        assertNotNull(validateServerUrl(""))
        assertNotNull(validateServerUrl("https://user:pass@example.com"))
        assertNotNull(validateServerUrl("https://example.com?x=1"))
    }

    @Test
    fun parsesSettingsPayload() {
        val parsed = parseServerSettings(
            """{"version":3,"playlists":[{"id":"p1","name":"Utama","url":"https://example.com/a.m3u"}]}""",
        )
        assertNotNull(parsed)
        val settings = parsed!!
        assertEquals(3, settings.version)
        assertEquals(1, settings.playlists.size)
        assertEquals("p1", settings.playlists.first().id)
        assertEquals("Utama", settings.playlists.first().name)
    }

    @Test
    fun rejectsMalformedPayload() {
        assertNull(parseServerSettings("not json"))
        assertNull(parseServerSettings("""{"playlists":[]}"""))
    }

    @Test
    fun mergeKeepsLocalPlaylistsAndUpdatesServerOnes() {
        val local = listOf(
            PlaylistSource("local-1", "Lokal", "https://local.example/a.m3u"),
            PlaylistSource("srv-1", "Lama", "https://old.example/a.m3u"),
        )
        val server = listOf(
            ServerPlaylist("srv-1", "Baru", "https://new.example/a.m3u"),
            ServerPlaylist("srv-2", "Kedua", "https://new.example/b.m3u"),
        )
        val merged = mergeServerPlaylists(local, setOf("srv-1"), server)
        assertEquals(listOf("local-1", "srv-1", "srv-2"), merged.playlists.map { it.id })
        assertEquals("https://local.example/a.m3u", merged.playlists[0].url)
        assertEquals("https://new.example/a.m3u", merged.playlists[1].url)
        assertEquals(setOf("srv-1", "srv-2"), merged.managedIds)
        assertTrue(merged.removedIds.isEmpty())
    }

    @Test
    fun removingServerPlaylistNeverRemovesLocalPlaylist() {
        val local = listOf(
            PlaylistSource("local-1", "Lokal", "https://local.example/a.m3u"),
            PlaylistSource("srv-1", "Server", "https://server.example/a.m3u"),
        )
        val merged = mergeServerPlaylists(local, setOf("srv-1"), emptyList())
        assertEquals(listOf("local-1"), merged.playlists.map { it.id })
        assertEquals(setOf("srv-1"), merged.removedIds)
        assertTrue(merged.managedIds.isEmpty())
    }
}
