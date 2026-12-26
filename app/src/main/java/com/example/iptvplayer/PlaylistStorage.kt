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

    private companion object {
        const val PREFERENCES_NAME = "iptv_player_settings"
        const val KEY_PLAYLIST_URL = "playlist_url"
    }
}
