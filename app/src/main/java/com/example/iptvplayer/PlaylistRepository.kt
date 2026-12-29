package com.example.iptvplayer

import java.io.IOException
import java.io.Reader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PlaylistException(message: String) : Exception(message)

internal fun validatePlaylistUrl(rawUrl: String): String? {
    val url = rawUrl.trim()
    if (url.isEmpty()) return "URL playlist tidak boleh kosong."

    val uri = try {
        URI(url)
    } catch (e: URISyntaxException) {
        return "Format URL playlist tidak valid."
    }

    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) {
        return "URL playlist harus diawali http:// atau https://."
    }
    return null
}

class PlaylistRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun parseContent(content: String): Playlist = withContext(ioDispatcher) {
        val playlist = M3uParser.parse(content)
        if (playlist.channels.isEmpty()) {
            throw PlaylistException("Playlist M3U tidak berisi channel yang valid.")
        }
        playlist
    }

    suspend fun load(rawUrl: String): Playlist = withContext(ioDispatcher) {
        val url = openUrl(rawUrl)
        val connection = try {
            url.openConnection() as? HttpURLConnection
                ?: throw PlaylistException("URL playlist harus menggunakan http atau https.")
        } catch (e: IOException) {
            throw PlaylistException("Tidak dapat membuka koneksi ke server.")
        }

        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty(
            "Accept",
            "audio/x-mpegurl, application/x-mpegurl, application/vnd.apple.mpegurl, text/plain, */*",
        )
        connection.setRequestProperty("User-Agent", "IptvPlayer/2.0")

        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw PlaylistException("Server mengembalikan HTTP $status.")
            }

            val content = connection.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { reader -> readLimited(reader) }

            val playlist = M3uParser.parse(content)
            if (playlist.channels.isEmpty()) {
                throw PlaylistException("Playlist tidak berisi channel M3U yang valid.")
            }
            playlist
        } catch (e: PlaylistException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw PlaylistException("Koneksi ke server timeout. Coba lagi.")
        } catch (e: IOException) {
            throw PlaylistException("Gagal mengunduh playlist. Periksa koneksi dan URL.")
        } finally {
            connection.disconnect()
        }
    }

    private fun openUrl(rawUrl: String): java.net.URL {
        val trimmed = rawUrl.trim()
        validatePlaylistUrl(trimmed)?.let { throw PlaylistException(it) }
        return try {
            URI(trimmed).toURL()
        } catch (e: Exception) {
            throw PlaylistException("Format URL playlist tidak valid.")
        }
    }

    private fun readLimited(reader: Reader): String {
        val builder = StringBuilder()
        val buffer = CharArray(8192)
        var total = 0

        while (true) {
            val read = reader.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_PLAYLIST_CHARS) {
                throw PlaylistException("Ukuran playlist terlalu besar (maksimal 5 MB).")
            }
            builder.append(buffer, 0, read)
        }
        return builder.toString()
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 20_000
        const val MAX_PLAYLIST_CHARS = 5 * 1024 * 1024
    }
}
