package com.example.iptvplayer

import android.content.Context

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

    private companion object {
        const val PREFERENCES_NAME = "iptv_player_settings"
        const val KEY_PLAYLIST_URL = "playlist_url"
        const val KEY_VIDEO_SCALE_MODE = "video_scale_mode"
    }
}
