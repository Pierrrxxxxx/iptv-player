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

    private fun favoritePreferencesKey(playlistId: String): String =
        "$KEY_FAVORITE_CHANNELS_PREFIX$playlistId"

    private fun hiddenCategoriesPreferencesKey(playlistId: String): String =
        "$KEY_HIDDEN_CATEGORIES_PREFIX$playlistId"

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
        const val KEY_FAVORITE_CHANNELS_PREFIX = "favorite_channels_"
        const val KEY_HIDDEN_CATEGORIES_PREFIX = "hidden_categories_"

        // Key lama sebelum dukungan multi-playlist; dipakai untuk migrasi otomatis.
        const val KEY_LEGACY_PLAYLIST_URL = "playlist_url"
        const val KEY_LEGACY_FAVORITE_CHANNELS = "favorite_channels"
    }
}
