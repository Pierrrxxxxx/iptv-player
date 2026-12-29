package com.example.iptvplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubPlaylistSyncTest {
    @Test
    fun validatesConfigAndBuildsEncodedContentsUrl() {
        assertNull(validateGitHubConfig("Pierrrxxxxx", "iptv-playlist", "playlist.json"))
        assertNotNull(validateGitHubOwner(""))
        assertNotNull(validateGitHubOwner("bad owner"))
        assertNotNull(validateGitHubRepo(""))
        assertNotNull(validateGitHubRepo("../x"))
        assertNotNull(validateGitHubPath(""))
        assertNotNull(validateGitHubPath("a/../playlist.json"))
        assertNotNull(validateGitHubPath("folder//playlist.json"))
        assertNotNull(validateGitHubToken("bad token"))
        assertNull(validateGitHubToken("github_pat_abc_123"))

        assertEquals("folder/my file.json", normalizeGitHubPath("/folder/my file.json"))
        assertEquals(
            "https://api.github.com/repos/Owner/Repo/contents/folder/my%20file.json",
            buildGitHubContentsUrl(GitHubRepoConfig("Owner", "Repo", "/folder/my file.json")),
        )
    }

    @Test
    fun extractsTokenFromTextFileStripsBomAndWhitespace() {
        assertEquals("github_pat_abc_123", extractGitHubTokenFromText("\uFEFF  github_pat_abc_123\n"))
        assertNotNull(validateGitHubToken(extractGitHubTokenFromText("github_pat_ab\ncd")))
    }

    @Test
    fun parsesPlaylistJsonAndSkipsInvalidOrDuplicateEntries() {
        val body = """
            [
              {"id":"p1","name":"Utama","url":"https://example.com/a.m3u"},
              {"id":"p1","name":"Dobel Id","url":"https://example.com/b.m3u"},
              {"id":"p2","name":"Dobel Url","url":"https://example.com/a.m3u"},
              {"id":"p3","name":"","url":"https://example.com/c.m3u"},
              {"id":"","name":"Tanpa Id","url":"https://example.com/d.m3u"},
              {"id":"p4","name":"Url Salah","url":"bukan-url"},
              "bukan objek"
            ]
        """.trimIndent()
        val parsed = parseGitHubPlaylists(body)
        assertNotNull(parsed)
        assertEquals(listOf("p1", "p3"), parsed!!.map { it.id })
        assertEquals("Playlist", parsed[1].name)
    }

    @Test
    fun rejectsNonArrayPlaylistJson() {
        assertNull(parseGitHubPlaylists("""{"playlists":[]}"""))
        assertNull(parseGitHubPlaylists("bukan json"))
        assertEquals(emptyList<GitHubPlaylist>(), parseGitHubPlaylists("[]"))
    }

    @Test
    fun detectsAndBuildsLocalM3uPlaylist() {
        val body = """
            #EXTM3U
            #EXTINF:-1 tvg-id="contoh-1" group-title="Rumah",Contoh Channel
            https://example.com
        """.trimIndent()
        assertTrue(isM3uGitHubPlaylist("playlist.m3u", body))
        assertTrue(isM3uGitHubPlaylist("folder/daftar.M3U8", ""))
        assertTrue(isM3uGitHubPlaylist("playlist.txt", body))
        assertFalse(isM3uGitHubPlaylist("playlist.json", "[]"))
        assertNotNull(parseGitHubM3uPlaylist(body))
        assertNull(parseGitHubM3uPlaylist("#EXTM3U\n# komentar saja"))

        val entry = buildGitHubLocalM3uPlaylist(
            GitHubRepoConfig("Owner", "Repo", "/playlist.m3u"),
            body,
        )
        assertNotNull(entry)
        assertEquals(GITHUB_LOCAL_M3U_ID, entry!!.id)
        assertEquals("Repo", entry.name)
        assertEquals("https://github.com/Owner/Repo/blob/HEAD/playlist.m3u", entry.url)
        assertTrue(entry.isLocalM3u)
        assertNull(buildGitHubLocalM3uPlaylist(GitHubRepoConfig("Owner", "Repo", "playlist.m3u"), "bukan m3u"))
    }

    @Test
    fun mergeLocalM3uReplacesManagedJsonPlaylistAndKeepsLocalUserPlaylist() {
        val local = listOf(
            PlaylistSource("local-1", "Lokal", "https://local.example/a.m3u"),
            PlaylistSource("gh-json", "JSON Lama", "https://old.example/a.m3u"),
        )
        val remote = listOf(
            GitHubPlaylist(
                id = GITHUB_LOCAL_M3U_ID,
                name = "playlist-rumah",
                url = "https://github.com/Pierrrxxxxx/playlist-rumah/blob/HEAD/playlist.m3u",
                isLocalM3u = true,
            ),
        )
        val merged = mergeGitHubPlaylists(local, setOf("gh-json"), emptySet(), remote)
        assertEquals(listOf("local-1", GITHUB_LOCAL_M3U_ID), merged.playlists.map { it.id })
        assertFalse(merged.playlists[0].isLocalM3u)
        assertTrue(merged.playlists[1].isLocalM3u)
        assertEquals(setOf("gh-json"), merged.removedIds)
        assertEquals(setOf(GITHUB_LOCAL_M3U_ID), merged.managedIds)
    }

    @Test
    fun mergeKeepsLocalPlaylistsAndUpdatesManagedOnes() {
        val local = listOf(
            PlaylistSource("local-1", "Lokal", "https://local.example/a.m3u"),
            PlaylistSource("gh-1", "Lama", "https://old.example/a.m3u"),
        )
        val remote = listOf(
            GitHubPlaylist("gh-1", "Baru", "https://new.example/a.m3u"),
            GitHubPlaylist("gh-2", "Kedua", "https://new.example/b.m3u"),
        )
        val merged = mergeGitHubPlaylists(local, setOf("gh-1"), emptySet(), remote)
        assertEquals(listOf("local-1", "gh-1", "gh-2"), merged.playlists.map { it.id })
        assertEquals("https://local.example/a.m3u", merged.playlists[0].url)
        assertEquals("https://new.example/a.m3u", merged.playlists[1].url)
        assertEquals("Kedua", merged.playlists[2].name)
        assertEquals(setOf("gh-1", "gh-2"), merged.managedIds)
        assertTrue(merged.removedIds.isEmpty())
    }

    @Test
    fun removingManagedPlaylistNeverRemovesLocalPlaylist() {
        val local = listOf(
            PlaylistSource("local-1", "Lokal", "https://local.example/a.m3u"),
            PlaylistSource("gh-1", "GitHub", "https://github.example/a.m3u"),
        )
        val merged = mergeGitHubPlaylists(local, setOf("gh-1"), emptySet(), emptyList())
        assertEquals(listOf("local-1"), merged.playlists.map { it.id })
        assertEquals(setOf("gh-1"), merged.removedIds)
        assertTrue(merged.managedIds.isEmpty())
    }

    @Test
    fun legacyServerPlaylistMergedByIdOrUrlWithoutDuplicates() {
        val local = listOf(
            PlaylistSource("srv-1", "Lama Id", "https://old.example/a.m3u"),
            PlaylistSource("srv-2", "Lama Url", "https://old.example/b.m3u"),
            PlaylistSource("srv-3", "Tidak Ada Di GitHub", "https://old.example/c.m3u"),
        )
        val remote = listOf(
            GitHubPlaylist("srv-1", "Baru Id", "https://new.example/a.m3u"),
            GitHubPlaylist("gh-2", "Baru Url", "https://old.example/b.m3u"),
            GitHubPlaylist("gh-2", "Duplikat Remote", "https://new.example/b.m3u"),
            GitHubPlaylist("gh-3", "Duplikat Url Remote", "https://old.example/b.m3u"),
        )
        val merged = mergeGitHubPlaylists(
            local = local,
            previouslyManagedIds = emptySet(),
            legacyServerIds = setOf("srv-1", "srv-2", "srv-3"),
            remote = remote,
        )
        assertEquals(listOf("srv-1", "srv-2", "srv-3"), merged.playlists.map { it.id })
        assertEquals("Baru Id", merged.playlists[0].name)
        assertEquals("https://new.example/a.m3u", merged.playlists[0].url)
        assertEquals("Baru Url", merged.playlists[1].name)
        assertEquals("https://old.example/b.m3u", merged.playlists[1].url)
        assertEquals("Tidak Ada Di GitHub", merged.playlists[2].name)
        // Legacy entries that matched become GitHub-managed; unmatched legacy stays local.
        assertEquals(setOf("srv-1", "srv-2"), merged.managedIds)
        assertEquals(setOf("srv-3"), merged.legacyRemainingIds)
        assertTrue(merged.removedIds.isEmpty())
    }

    @Test
    fun errorTextRedactsTokenAndBearerHeader() {
        val token = "github_pat_rahasia_123"
        val text = sanitizeGitHubErrorText("Authorization: Bearer abc.def token=$token", token)
        assertFalse(text.contains(token))
        assertFalse(text.contains("abc.def"))
        assertTrue(text.contains("Bearer <redacted>"))
        assertTrue(text.contains("<redacted>"))
    }

    @Test
    fun formatsFailureWithoutLeakingToken() {
        val token = "github_pat_rahasia_456"
        val error = GitHubSyncException("Token $token ditolak", httpStatus = 401)
        val formatted = formatGitHubFailure("Sinkron GitHub gagal", error, token)
        assertTrue(formatted.contains("GitHubSyncException"))
        assertTrue(formatted.contains("(HTTP 401)"))
        assertFalse(formatted.contains(token))
    }
}
