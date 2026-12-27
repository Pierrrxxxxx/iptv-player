package com.example.iptvplayer

import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

internal data class ServerPlaylist(
    val id: String,
    val name: String,
    val url: String,
)

internal data class ServerSettings(
    val version: Int,
    val playlists: List<ServerPlaylist>,
)

internal data class ServerPlaylistMerge(
    val playlists: List<PlaylistSource>,
    val managedIds: Set<String>,
    val removedIds: Set<String>,
)

internal fun normalizeServerUrl(raw: String): String = raw.trim().trimEnd('/')

internal fun validateServerUrl(raw: String): String? {
    val url = normalizeServerUrl(raw)
    if (url.isEmpty()) return "URL server tidak boleh kosong."
    val uri = try {
        URI(url)
    } catch (e: Exception) {
        return "Format URL server tidak valid."
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) {
        return "URL server wajib menggunakan https://."
    }
    if (uri.host.isNullOrBlank()) return "URL server tidak memiliki host."
    if (!uri.userInfo.isNullOrEmpty()) return "URL server tidak boleh berisi username/password."
    if (!uri.query.isNullOrEmpty() || !uri.fragment.isNullOrEmpty()) {
        return "URL server tidak boleh berisi query atau fragment."
    }
    return null
}

internal fun parseServerSettings(body: String): ServerSettings? = try {
    val root = JSONObject(body)
    val version = root.optInt("version", -1)
    val array = root.optJSONArray("playlists")
    if (version < 0 || array == null) {
        null
    } else {
        val playlists = buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = item.optString("name").takeIf { it.isNotBlank() } ?: "Playlist"
                val url = item.optString("url").takeIf { it.isNotBlank() } ?: continue
                if (validatePlaylistUrl(url) != null) continue
                add(ServerPlaylist(id, name, url))
            }
        }
        ServerSettings(version, playlists)
    }
} catch (e: Exception) {
    null
}

internal fun serverPlaylistsToJson(playlists: List<ServerPlaylist>): String {
    val array = JSONArray()
    for (playlist in playlists) {
        array.put(
            JSONObject()
                .put("id", playlist.id)
                .put("name", playlist.name)
                .put("url", playlist.url),
        )
    }
    return array.toString()
}

/**
 * Server playlists are upserted by id. Playlists created locally on the TV (not previously
 * managed by the server) are always kept, so a sync never deletes the user's own playlists.
 */
internal fun mergeServerPlaylists(
    local: List<PlaylistSource>,
    previouslyManagedIds: Set<String>,
    server: List<ServerPlaylist>,
): ServerPlaylistMerge {
    val serverById = server.associateBy { it.id }
    val serverOrder = server.map { it.id }
    val result = mutableListOf<PlaylistSource>()

    for (playlist in local) {
        if (playlist.id in previouslyManagedIds) {
            val updated = serverById[playlist.id]
            if (updated != null) {
                result += PlaylistSource(updated.id, updated.name, updated.url)
            }
        } else {
            result += playlist
        }
    }
    val existingIds = result.map { it.id }.toSet()
    for (id in serverOrder) {
        if (id !in existingIds) {
            val updated = serverById.getValue(id)
            result += PlaylistSource(updated.id, updated.name, updated.url)
        }
    }
    val newManagedIds = server.map { it.id }.toSet()
    val removed = previouslyManagedIds - newManagedIds
    return ServerPlaylistMerge(
        playlists = result,
        managedIds = newManagedIds,
        removedIds = removed,
    )
}
