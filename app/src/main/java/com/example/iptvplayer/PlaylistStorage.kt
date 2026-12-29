package com.example.iptvplayer

import android.content.Context
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class PlaylistSource(
    val id: String,
    val name: String,
    val url: String,
    val isLocalM3u: Boolean = false,
)

internal fun Channel.favoriteKey(): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$name\u0000$url".toByteArray(Charsets.UTF_8))
    return buildString(digest.size * 2) {
        for (byte in digest) {
            val value = byte.toInt() and 0xFF
            append(HEX_DIGITS[value ushr 4])
            append(HEX_DIGITS[value and 0x0F])
        }
    }
}

internal fun Channel.drmOverrideKey(): String = favoriteKey()

private const val HEX_DIGITS = "0123456789abcdef"

class PlaylistStorage(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    init {
        migrateLegacyIfNeeded()
        migrateLegacyServerSession()
    }

    private fun migrateLegacyIfNeeded() {
        if (preferences.contains(KEY_PLAYLISTS_JSON)) return
        val legacyUrl = preferences.getString(KEY_LEGACY_PLAYLIST_URL, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return
        val id = UUID.randomUUID().toString()
        val playlist = PlaylistSource(
            id = id,
            name = legacyPlaylistName(legacyUrl),
            url = legacyUrl,
        )
        savePlaylists(listOf(playlist))
        preferences.edit().putString(KEY_ACTIVE_PLAYLIST_ID, id).apply()
        val legacyFavorites = preferences
            .getStringSet(KEY_LEGACY_FAVORITE_CHANNELS, emptySet())
            ?.toSet()
            .orEmpty()
        if (legacyFavorites.isNotEmpty()) {
            saveFavoriteKeys(id, legacyFavorites)
        }
        // Key lama sengaja tidak dihapus agar tetap jadi cadangan migrasi.
    }

    fun getPlaylists(): List<PlaylistSource> {
        val raw = preferences.getString(KEY_PLAYLISTS_JSON, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = item.optString("name").takeIf { it.isNotBlank() } ?: "Playlist"
                    val url = item.optString("url").takeIf { it.isNotBlank() } ?: continue
                    add(
                        PlaylistSource(
                            id = id,
                            name = name,
                            url = url,
                            isLocalM3u = item.optBoolean("local_m3u", false),
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun savePlaylists(playlists: List<PlaylistSource>) {
        val array = JSONArray()
        for (playlist in playlists) {
            val item = JSONObject()
                .put("id", playlist.id)
                .put("name", playlist.name)
                .put("url", playlist.url)
            if (playlist.isLocalM3u) item.put("local_m3u", true)
            array.put(item)
        }
        preferences.edit().putString(KEY_PLAYLISTS_JSON, array.toString()).apply()
    }

    fun getActivePlaylist(): PlaylistSource? {
        val playlists = getPlaylists()
        if (playlists.isEmpty()) return null
        val activeId = preferences.getString(KEY_ACTIVE_PLAYLIST_ID, null)
        return playlists.firstOrNull { it.id == activeId }
            ?: playlists.first().also { setActivePlaylist(it.id) }
    }

    fun setActivePlaylist(id: String) {
        preferences.edit().putString(KEY_ACTIVE_PLAYLIST_ID, id).apply()
    }

    fun addPlaylist(name: String, url: String): PlaylistSource {
        val playlists = getPlaylists().toMutableList()
        val cleanName = name.trim().ifEmpty { "Playlist ${playlists.size + 1}" }
        val playlist = PlaylistSource(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            url = url.trim(),
        )
        playlists += playlist
        savePlaylists(playlists)
        if (preferences.getString(KEY_ACTIVE_PLAYLIST_ID, null) == null) {
            setActivePlaylist(playlist.id)
        }
        return playlist
    }

    fun updatePlaylist(id: String, name: String, url: String): Boolean {
        val playlists = getPlaylists().toMutableList()
        val index = playlists.indexOfFirst { it.id == id }
        if (index == -1) return false
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return false
        val cleanName = name.trim().ifEmpty { playlists[index].name }
        playlists[index] = playlists[index].copy(name = cleanName, url = cleanUrl)
        savePlaylists(playlists)
        return true
    }

    fun deletePlaylist(id: String): PlaylistSource? {
        val playlists = getPlaylists().toMutableList()
        if (playlists.none { it.id == id }) return getActivePlaylist()
        playlists.removeAll { it.id == id }
        savePlaylists(playlists)
        preferences.edit()
            .remove(favoritePreferencesKey(id))
            .remove(hiddenCategoriesPreferencesKey(id))
            .remove(drmOverridesPreferencesKey(id))
            .remove(localPlaylistContentKey(id))
            .apply()

        val activeId = preferences.getString(KEY_ACTIVE_PLAYLIST_ID, null)
        if (activeId == id || activeId == null) {
            val next = playlists.firstOrNull()
            if (next != null) {
                setActivePlaylist(next.id)
            } else {
                preferences.edit().remove(KEY_ACTIVE_PLAYLIST_ID).apply()
            }
        }
        return getActivePlaylist()
    }

    fun getVideoScaleMode(): VideoScaleMode = VideoScaleMode.fromName(
        preferences.getString(KEY_VIDEO_SCALE_MODE, null),
    )

    fun saveVideoScaleMode(mode: VideoScaleMode) {
        preferences.edit().putString(KEY_VIDEO_SCALE_MODE, mode.name).apply()
    }

    fun getPlayerVolumeGain(): Float = PlayerVolumeGain.sanitize(
        preferences.getFloat(KEY_PLAYER_VOLUME_GAIN, PlayerVolumeGain.MAX_GAIN),
    )

    fun savePlayerVolumeGain(gain: Float) {
        preferences.edit()
            .putFloat(KEY_PLAYER_VOLUME_GAIN, PlayerVolumeGain.sanitize(gain))
            .apply()
    }

    fun getFavoriteKeys(playlistId: String): Set<String> = preferences
        .getStringSet(favoritePreferencesKey(playlistId), emptySet())
        ?.toSet()
        ?: emptySet()

    fun saveFavoriteKeys(playlistId: String, keys: Set<String>) {
        preferences.edit().putStringSet(favoritePreferencesKey(playlistId), keys).apply()
    }

    fun getHiddenCategories(playlistId: String): Set<String> = preferences
        .getStringSet(hiddenCategoriesPreferencesKey(playlistId), emptySet())
        ?.toSet()
        ?: emptySet()

    fun saveHiddenCategories(playlistId: String, categories: Set<String>) {
        preferences.edit()
            .putStringSet(hiddenCategoriesPreferencesKey(playlistId), categories)
            .apply()
    }

    fun getDrmOverrides(playlistId: String): Map<String, ChannelDrmOverride> {
        val raw = preferences.getString(drmOverridesPreferencesKey(playlistId), null)
            ?: return emptyMap()
        return parseDrmOverridesJson(raw)
    }

    fun saveDrmOverride(
        playlistId: String,
        channelKey: String,
        override: ChannelDrmOverride?,
    ) {
        val current = getDrmOverrides(playlistId).toMutableMap()
        if (override == null || !isSupportedLicenseUrl(override.licenseUrl)) {
            current.remove(channelKey)
        } else {
            current[channelKey] = override
        }
        val key = drmOverridesPreferencesKey(playlistId)
        if (current.isEmpty()) {
            preferences.edit().remove(key).apply()
        } else {
            preferences.edit().putString(key, encodeDrmOverridesJson(current)).apply()
        }
    }

    /**
     * Clears the old server pairing session (including the old plaintext device token) while
     * keeping every local playlist intact. Old server-managed playlist ids are remembered
     * separately so the GitHub sync can merge matching id/url entries without creating doubles,
     * and those playlists are never silently deleted if they are absent from playlist.json.
     */
    private fun migrateLegacyServerSession() {
        val editor = preferences.edit()
        var changed = false
        val oldManaged = preferences.getStringSet(KEY_LEGACY_MANAGED_PLAYLIST_IDS, null)
        if (!oldManaged.isNullOrEmpty()) {
            val merged = getLegacyServerPlaylistIds() + oldManaged
            editor.putStringSet(KEY_LEGACY_SERVER_PLAYLIST_IDS, merged)
            changed = true
        }
        for (key in LEGACY_SERVER_KEYS) {
            if (preferences.contains(key)) {
                editor.remove(key)
                changed = true
            }
        }
        if (changed) editor.apply()
    }

    fun getGitHubConfig(): GitHubRepoConfig? {
        val owner = preferences.getString(KEY_GITHUB_OWNER, null)?.trim().orEmpty()
        val repo = preferences.getString(KEY_GITHUB_REPO, null)?.trim().orEmpty()
        val path = preferences.getString(KEY_GITHUB_PATH, null)?.trim().orEmpty()
        if (owner.isEmpty() || repo.isEmpty() || path.isEmpty()) return null
        return GitHubRepoConfig(owner = owner, repo = repo, path = path)
    }

    fun getGitHubToken(): String? {
        val encrypted = preferences.getString(KEY_GITHUB_TOKEN_ENCRYPTED, null) ?: return null
        val token = TokenVault.decrypt(appContext, encrypted)
        if (token.isNullOrBlank()) {
            preferences.edit().remove(KEY_GITHUB_TOKEN_ENCRYPTED).apply()
            return null
        }
        return token
    }

    fun hasGitHubToken(): Boolean = getGitHubToken() != null

    /**
     * Saves the repository settings. When [token] is null/blank the previously stored
     * (encrypted) token is kept. Returns false when encryption failed.
     */
    fun saveGitHubConfig(owner: String, repo: String, path: String, token: String?): Boolean {
        val editor = preferences.edit()
            .putString(KEY_GITHUB_OWNER, owner.trim())
            .putString(KEY_GITHUB_REPO, repo.trim())
            .putString(KEY_GITHUB_PATH, normalizeGitHubPath(path))
            .remove(KEY_GITHUB_ETAG)
            .remove(KEY_GITHUB_LAST_ERROR)
        if (!token.isNullOrBlank()) {
            val encrypted = try {
                TokenVault.encrypt(appContext, token.trim())
            } catch (e: Exception) {
                return false
            }
            editor.putString(KEY_GITHUB_TOKEN_ENCRYPTED, encrypted)
        }
        editor.apply()
        return true
    }

    fun clearGitHubConfig() {
        preferences.edit()
            .remove(KEY_GITHUB_OWNER)
            .remove(KEY_GITHUB_REPO)
            .remove(KEY_GITHUB_PATH)
            .remove(KEY_GITHUB_TOKEN_ENCRYPTED)
            .remove(KEY_GITHUB_ETAG)
            .remove(KEY_GITHUB_LAST_SUCCESS)
            .remove(KEY_GITHUB_LAST_ERROR)
            .remove(KEY_GITHUB_MANAGED_PLAYLIST_IDS)
            .remove(KEY_LEGACY_SERVER_PLAYLIST_IDS)
            .apply()
        TokenVault.deleteKey()
    }

    fun getGitHubEtag(): String? = preferences.getString(KEY_GITHUB_ETAG, null)

    fun getGitHubLastSuccessAt(): Long? = preferences.getLong(KEY_GITHUB_LAST_SUCCESS, 0L).takeIf { it > 0L }

    fun getGitHubLastError(): String? = preferences.getString(KEY_GITHUB_LAST_ERROR, null)

    fun getGitHubManagedPlaylistIds(): Set<String> =
        preferences.getStringSet(KEY_GITHUB_MANAGED_PLAYLIST_IDS, emptySet())?.toSet().orEmpty()

    fun getLegacyServerPlaylistIds(): Set<String> =
        preferences.getStringSet(KEY_LEGACY_SERVER_PLAYLIST_IDS, emptySet())?.toSet().orEmpty()

    fun saveGitHubSyncSuccess(at: Long) {
        preferences.edit()
            .putLong(KEY_GITHUB_LAST_SUCCESS, at)
            .remove(KEY_GITHUB_LAST_ERROR)
            .apply()
    }

    fun saveGitHubSyncError(message: String) {
        preferences.edit().putString(KEY_GITHUB_LAST_ERROR, message).apply()
    }

    /**
     * Applies GitHub playlists while keeping local-only playlists untouched. Only playlists
     * previously managed by this GitHub sync are removed when they disappear from playlist.json.
     */
    fun getLocalPlaylistContent(playlistId: String): String? =
        preferences.getString(localPlaylistContentKey(playlistId), null)

    internal fun applyGitHubPlaylists(
        remote: List<GitHubPlaylist>,
        etag: String?,
        localContents: Map<String, String> = emptyMap(),
    ): GitHubPlaylistMerge {
        val merge = mergeGitHubPlaylists(
            local = getPlaylists(),
            previouslyManagedIds = getGitHubManagedPlaylistIds(),
            legacyServerIds = getLegacyServerPlaylistIds(),
            remote = remote,
        )
        savePlaylists(merge.playlists)
        val contentEditor = preferences.edit()
        for (id in merge.removedIds) {
            contentEditor.remove(localPlaylistContentKey(id))
        }
        for ((id, content) in localContents) {
            contentEditor.putString(localPlaylistContentKey(id), content)
        }
        for (playlist in merge.playlists) {
            if (!playlist.isLocalM3u) contentEditor.remove(localPlaylistContentKey(playlist.id))
        }
        contentEditor.apply()
        if (merge.removedIds.isNotEmpty()) {
            val editor = preferences.edit()
            for (removedId in merge.removedIds) {
                editor.remove(favoritePreferencesKey(removedId))
                editor.remove(hiddenCategoriesPreferencesKey(removedId))
                editor.remove(drmOverridesPreferencesKey(removedId))
            }
            editor.apply()
        }
        val activeId = preferences.getString(KEY_ACTIVE_PLAYLIST_ID, null)
        if (activeId == null || merge.playlists.none { it.id == activeId }) {
            val next = merge.playlists.firstOrNull()
            if (next != null) {
                setActivePlaylist(next.id)
            } else {
                preferences.edit().remove(KEY_ACTIVE_PLAYLIST_ID).apply()
            }
        }
        val editor = preferences.edit()
            .putStringSet(KEY_GITHUB_MANAGED_PLAYLIST_IDS, merge.managedIds)
            .putStringSet(KEY_LEGACY_SERVER_PLAYLIST_IDS, merge.legacyRemainingIds)
            .putLong(KEY_GITHUB_LAST_SUCCESS, System.currentTimeMillis())
            .remove(KEY_GITHUB_LAST_ERROR)
        if (etag != null) editor.putString(KEY_GITHUB_ETAG, etag) else editor.remove(KEY_GITHUB_ETAG)
        editor.apply()
        return merge
    }

    private fun favoritePreferencesKey(playlistId: String): String =
        "$KEY_FAVORITE_CHANNELS_PREFIX$playlistId"

    private fun hiddenCategoriesPreferencesKey(playlistId: String): String =
        "$KEY_HIDDEN_CATEGORIES_PREFIX$playlistId"

    private fun drmOverridesPreferencesKey(playlistId: String): String =
        "$KEY_DRM_OVERRIDES_PREFIX$playlistId"

    private fun localPlaylistContentKey(playlistId: String): String =
        "$KEY_LOCAL_M3U_CONTENT_PREFIX$playlistId"

    private fun legacyPlaylistName(url: String): String = try {
        URI(url).host
            ?.removePrefix("www.")
            ?.takeIf { it.isNotBlank() }
            ?: "Playlist 1"
    } catch (e: Exception) {
        "Playlist 1"
    }

    private companion object {
        const val PREFERENCES_NAME = "iptv_player_settings"
        const val KEY_PLAYLISTS_JSON = "playlists_json"
        const val KEY_ACTIVE_PLAYLIST_ID = "active_playlist_id"
        const val KEY_VIDEO_SCALE_MODE = "video_scale_mode"
        const val KEY_PLAYER_VOLUME_GAIN = "player_volume_gain"
        const val KEY_FAVORITE_CHANNELS_PREFIX = "favorite_channels_"
        const val KEY_HIDDEN_CATEGORIES_PREFIX = "hidden_categories_"
        const val KEY_DRM_OVERRIDES_PREFIX = "drm_overrides_"
        const val KEY_LOCAL_M3U_CONTENT_PREFIX = "local_m3u_content_"

        // Key lama sebelum dukungan multi-playlist; dipakai untuk migrasi otomatis.
        const val KEY_LEGACY_PLAYLIST_URL = "playlist_url"
        const val KEY_LEGACY_FAVORITE_CHANNELS = "favorite_channels"

        // Key lama sesi server (dihapus lewat migrasi, playlist tidak disentuh).
        const val KEY_LEGACY_MANAGED_PLAYLIST_IDS = "managed_playlist_ids"
        val LEGACY_SERVER_KEYS = listOf(
            "server_url",
            "device_token",
            "device_id",
            "settings_version",
            "last_settings_json",
            "managed_playlist_ids",
        )

        const val KEY_LEGACY_SERVER_PLAYLIST_IDS = "legacy_server_playlist_ids"
        const val KEY_GITHUB_OWNER = "github_owner"
        const val KEY_GITHUB_REPO = "github_repo"
        const val KEY_GITHUB_PATH = "github_path"
        const val KEY_GITHUB_TOKEN_ENCRYPTED = "github_token_encrypted"
        const val KEY_GITHUB_ETAG = "github_etag"
        const val KEY_GITHUB_LAST_SUCCESS = "github_last_success"
        const val KEY_GITHUB_LAST_ERROR = "github_last_error"
        const val KEY_GITHUB_MANAGED_PLAYLIST_IDS = "github_managed_playlist_ids"
    }
}
