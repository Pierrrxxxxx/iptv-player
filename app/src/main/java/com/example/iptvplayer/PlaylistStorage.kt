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
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    init {
        migrateLegacyIfNeeded()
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
                    add(PlaylistSource(id = id, name = name, url = url))
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun savePlaylists(playlists: List<PlaylistSource>) {
        val array = JSONArray()
        for (playlist in playlists) {
            array.put(
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("url", playlist.url),
            )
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

    fun getServerUrl(): String? = preferences.getString(KEY_SERVER_URL, null)

    fun getDeviceToken(): String? = preferences.getString(KEY_DEVICE_TOKEN, null)

    fun getDeviceId(): String? = preferences.getString(KEY_DEVICE_ID, null)

    fun saveDeviceSession(serverUrl: String, token: String, deviceId: String) {
        preferences.edit()
            .putString(KEY_SERVER_URL, normalizeServerUrl(serverUrl))
            .putString(KEY_DEVICE_TOKEN, token)
            .putString(KEY_DEVICE_ID, deviceId)
            .putInt(KEY_SETTINGS_VERSION, 0)
            .apply()
    }

    fun clearDeviceToken() {
        preferences.edit()
            .remove(KEY_DEVICE_TOKEN)
            .remove(KEY_DEVICE_ID)
            .apply()
    }

    fun getSettingsVersion(): Int = preferences.getInt(KEY_SETTINGS_VERSION, 0)

    fun getLastSettingsJson(): String? = preferences.getString(KEY_LAST_SETTINGS_JSON, null)

    fun getManagedPlaylistIds(): Set<String> =
        preferences.getStringSet(KEY_MANAGED_PLAYLIST_IDS, emptySet())?.toSet().orEmpty()

    /**
     * Applies server playlists while keeping local-only playlists untouched. Only playlists
     * previously delivered by the server are updated or removed by this call.
     */
    internal fun applyServerPlaylists(serverPlaylists: List<ServerPlaylist>, version: Int, snapshotJson: String?): ServerPlaylistMerge {
        val merge = mergeServerPlaylists(
            local = getPlaylists(),
            previouslyManagedIds = getManagedPlaylistIds(),
            server = serverPlaylists,
        )
        savePlaylists(merge.playlists)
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
        preferences.edit()
            .putStringSet(KEY_MANAGED_PLAYLIST_IDS, merge.managedIds)
            .putInt(KEY_SETTINGS_VERSION, version)
            .apply {
                if (snapshotJson != null) putString(KEY_LAST_SETTINGS_JSON, snapshotJson)
            }
            .apply()
        return merge
    }

    private fun favoritePreferencesKey(playlistId: String): String =
        "$KEY_FAVORITE_CHANNELS_PREFIX$playlistId"

    private fun hiddenCategoriesPreferencesKey(playlistId: String): String =
        "$KEY_HIDDEN_CATEGORIES_PREFIX$playlistId"

    private fun drmOverridesPreferencesKey(playlistId: String): String =
        "$KEY_DRM_OVERRIDES_PREFIX$playlistId"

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

        // Key lama sebelum dukungan multi-playlist; dipakai untuk migrasi otomatis.
        const val KEY_LEGACY_PLAYLIST_URL = "playlist_url"
        const val KEY_LEGACY_FAVORITE_CHANNELS = "favorite_channels"

        const val KEY_SERVER_URL = "server_url"
        const val KEY_DEVICE_TOKEN = "device_token"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_SETTINGS_VERSION = "settings_version"
        const val KEY_MANAGED_PLAYLIST_IDS = "managed_playlist_ids"
        const val KEY_LAST_SETTINGS_JSON = "last_settings_json"
    }
}
