package com.example.iptvplayer

import android.content.Context
import java.security.MessageDigest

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

    fun getPlaylistUrl(): String? = preferences
        .getString(KEY_PLAYLIST_URL, null)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    fun savePlaylistUrl(url: String) {
        preferences.edit().putString(KEY_PLAYLIST_URL, url).apply()
    }

    fun getVideoScaleMode(): VideoScaleMode = VideoScaleMode.fromName(
        preferences.getString(KEY_VIDEO_SCALE_MODE, null),
    )

    fun saveVideoScaleMode(mode: VideoScaleMode) {
        preferences.edit().putString(KEY_VIDEO_SCALE_MODE, mode.name).apply()
    }

    fun getFavoriteKeys(): Set<String> = preferences
        .getStringSet(KEY_FAVORITE_CHANNELS, emptySet())
        ?.toSet()
        ?: emptySet()

    fun saveFavoriteKeys(keys: Set<String>) {
        preferences.edit().putStringSet(KEY_FAVORITE_CHANNELS, keys).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "iptv_player_settings"
        const val KEY_PLAYLIST_URL = "playlist_url"
        const val KEY_VIDEO_SCALE_MODE = "video_scale_mode"
        const val KEY_FAVORITE_CHANNELS = "favorite_channels"
    }
}
