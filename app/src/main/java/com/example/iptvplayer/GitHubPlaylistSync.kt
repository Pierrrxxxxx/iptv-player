package com.example.iptvplayer

import android.content.Context
import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal data class GitHubPlaylist(
    val id: String,
    val name: String,
    val url: String,
    val isLocalM3u: Boolean = false,
)

internal const val GITHUB_LOCAL_M3U_ID = "github-local-m3u"

data class GitHubRepoConfig(
    val owner: String,
    val repo: String,
    val path: String,
)

internal data class GitHubPlaylistMerge(
    val playlists: List<PlaylistSource>,
    val managedIds: Set<String>,
    val legacyRemainingIds: Set<String>,
    val removedIds: Set<String>,
)

internal data class GitHubSyncFailureInfo(
    val exceptionClass: String,
    val httpStatus: Int?,
    val message: String,
)

internal fun normalizeGitHubPath(raw: String): String = raw.trim().trimStart('/')

internal fun validateGitHubOwner(raw: String): String? {
    val owner = raw.trim()
    if (owner.isEmpty()) return "Owner tidak boleh kosong."
    if (!Regex("""^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})$""").matches(owner)) {
        return "Nama owner tidak valid."
    }
    return null
}

internal fun validateGitHubRepo(raw: String): String? {
    val repo = raw.trim()
    if (repo.isEmpty()) return "Nama repo tidak boleh kosong."
    if (repo == "." || repo == ".." || !Regex("""^[A-Za-z0-9._-]{1,100}$""").matches(repo)) {
        return "Nama repo tidak valid."
    }
    return null
}

internal fun validateGitHubPath(raw: String): String? {
    val path = normalizeGitHubPath(raw)
    if (path.isEmpty()) return "Path file playlist tidak boleh kosong."
    if (path.length > 512) return "Path terlalu panjang."
    if (path.contains('\\') || path.contains('?') || path.contains('#') || path.any { it.isISOControl() }) {
        return "Path hanya boleh berisi nama folder dan file."
    }
    val segments = path.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
        return "Path tidak boleh berisi segmen kosong, '.' atau '..'."
    }
    return null
}

internal fun validateGitHubToken(raw: String): String? {
    val token = raw.trim()
    if (token.isEmpty()) return "Token GitHub tidak boleh kosong."
    if (token.any { it.isWhitespace() || it.isISOControl() }) return "Token GitHub tidak valid."
    if (token.length > 512) return "Token GitHub terlalu panjang."
    return null
}

internal fun validateGitHubConfig(owner: String, repo: String, path: String): String? =
    validateGitHubOwner(owner) ?: validateGitHubRepo(repo) ?: validateGitHubPath(path)

/**
 * Reads a token from a plain .txt file: strips UTF-8 BOM and surrounding whitespace.
 * Multiple lines / internal whitespace are left intact so validateGitHubToken rejects them.
 */
internal fun extractGitHubTokenFromText(raw: String): String =
    raw.removePrefix("\uFEFF").trim()

internal fun buildGitHubContentsUrl(config: GitHubRepoConfig): String {
    fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    val path = normalizeGitHubPath(config.path)
        .split('/')
        .joinToString("/") { encode(it) }
    return "https://api.github.com/repos/${encode(config.owner.trim())}/${encode(config.repo.trim())}/contents/$path"
}

/**
 * Parses playlist.json ([{"id","name","url"}]). Returns null only when the body is not a JSON
 * array; individual invalid or duplicate entries are skipped.
 */
internal fun parseGitHubPlaylists(body: String): List<GitHubPlaylist>? {
    val array = try {
        JSONArray(body)
    } catch (e: Exception) {
        return null
    }
    val result = mutableListOf<GitHubPlaylist>()
    val seenIds = mutableSetOf<String>()
    val seenUrls = mutableSetOf<String>()
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val id = item.optString("id").trim().takeIf { it.isNotBlank() } ?: continue
        val name = item.optString("name").trim().takeIf { it.isNotBlank() } ?: "Playlist"
        val url = item.optString("url").trim().takeIf { it.isNotBlank() } ?: continue
        if (validatePlaylistUrl(url) != null) continue
        if (!seenIds.add(id)) continue
        if (!seenUrls.add(url)) continue
        result += GitHubPlaylist(id = id, name = name, url = url)
    }
    return result
}

internal fun isM3uGitHubPlaylist(path: String, body: String): Boolean {
    val lowerPath = normalizeGitHubPath(path).lowercase(Locale.ROOT)
    if (lowerPath.endsWith(".m3u") || lowerPath.endsWith(".m3u8")) return true
    return body.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        .startsWith("#EXTM3U", ignoreCase = true)
}

/**
 * Parses an M3U file fetched from GitHub. Returns null when the content has no valid channel.
 */
internal fun parseGitHubM3uPlaylist(body: String): Playlist? {
    val playlist = M3uParser.parse(body)
    return playlist.takeIf { it.channels.isNotEmpty() }
}

internal fun buildGitHubLocalM3uPlaylist(
    config: GitHubRepoConfig,
    body: String,
): GitHubPlaylist? {
    if (parseGitHubM3uPlaylist(body) == null) return null
    val owner = config.owner.trim()
    val repo = config.repo.trim()
    val path = normalizeGitHubPath(config.path)
    return GitHubPlaylist(
        id = GITHUB_LOCAL_M3U_ID,
        name = repo.ifBlank { "GitHub M3U" },
        url = "https://github.com/$owner/$repo/blob/HEAD/$path",
        isLocalM3u = true,
    )
}

/**
 * Merges remote GitHub playlists without ever deleting playlists that were not previously
 * managed by this sync (or by the legacy server pairing). A remote entry that has the same id
 * OR url as an old server playlist is merged into that single existing entry. Duplicate entries
 * in the remote list are collapsed by id and url.
 */
internal fun mergeGitHubPlaylists(
    local: List<PlaylistSource>,
    previouslyManagedIds: Set<String>,
    legacyServerIds: Set<String>,
    remote: List<GitHubPlaylist>,
): GitHubPlaylistMerge {
    val unmatchedRemote = mutableListOf<GitHubPlaylist>()
    val remoteIds = mutableSetOf<String>()
    val remoteUrls = mutableSetOf<String>()
    for (entry in remote) {
        if (remoteIds.add(entry.id) && remoteUrls.add(entry.url)) {
            unmatchedRemote += entry
        }
    }

    val result = mutableListOf<PlaylistSource>()
    val managedIds = mutableSetOf<String>()
    val legacyRemainingIds = mutableSetOf<String>()
    val removedIds = mutableSetOf<String>()

    for (playlist in local) {
        val wasManaged = playlist.id in previouslyManagedIds
        val wasLegacyServer = playlist.id in legacyServerIds
        var matchIndex = unmatchedRemote.indexOfFirst { it.id == playlist.id }
        if (matchIndex < 0) {
            matchIndex = unmatchedRemote.indexOfFirst { it.url == playlist.url }
        }
        if (matchIndex >= 0) {
            val remoteEntry = unmatchedRemote.removeAt(matchIndex)
            result += PlaylistSource(
                id = playlist.id,
                name = remoteEntry.name,
                url = remoteEntry.url,
                isLocalM3u = remoteEntry.isLocalM3u,
            )
            if (wasManaged || wasLegacyServer) {
                managedIds += playlist.id
            }
        } else if (wasManaged) {
            removedIds += playlist.id
        } else {
            result += playlist
            if (wasLegacyServer) legacyRemainingIds += playlist.id
        }
    }

    for (entry in unmatchedRemote) {
        if (result.any { it.id == entry.id || it.url == entry.url }) continue
        result += PlaylistSource(
            id = entry.id,
            name = entry.name,
            url = entry.url,
            isLocalM3u = entry.isLocalM3u,
        )
        managedIds += entry.id
    }

    return GitHubPlaylistMerge(
        playlists = result,
        managedIds = managedIds,
        legacyRemainingIds = legacyRemainingIds,
        removedIds = removedIds,
    )
}

internal open class GitHubSyncException(
    message: String,
    val httpStatus: Int? = null,
    val exceptionClass: String = "GitHubSyncException",
    cause: Throwable? = null,
) : Exception(message, cause)

private val bearerTokenPattern = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")

internal fun sanitizeGitHubErrorText(text: String, token: String? = null): String {
    var sanitized = bearerTokenPattern.replace(text, "Bearer <redacted>")
    if (!token.isNullOrBlank()) {
        sanitized = sanitized.replace(token, "<redacted>")
    }
    return sanitized
}

internal fun Throwable.toGitHubFailureInfo(token: String? = null): GitHubSyncFailureInfo {
    var current: Throwable? = this
    var sync: GitHubSyncException? = null
    while (current != null) {
        if (current is GitHubSyncException) {
            sync = current
            break
        }
        current = current.cause
    }
    val className = sync?.exceptionClass?.takeIf { it.isNotBlank() } ?: javaClass.simpleName.ifBlank { javaClass.name }
    val text = sanitizeGitHubErrorText(message.orEmpty().trim(), token)
        .ifBlank { "kesalahan tidak dikenal" }
    return GitHubSyncFailureInfo(className, sync?.httpStatus, text)
}

internal fun formatGitHubFailure(prefix: String, error: Throwable, token: String? = null): String {
    val info = error.toGitHubFailureInfo(token)
    val http = info.httpStatus?.let { "HTTP $it" } ?: "HTTP -"
    return "$prefix: ${info.exceptionClass} ($http) - ${info.message}"
}

internal sealed interface GitHubFetchResult {
    data object NotModified : GitHubFetchResult
    data class Updated(
        val playlists: List<GitHubPlaylist>,
        val etag: String?,
        val localM3uContent: Map<String, String> = emptyMap(),
    ) : GitHubFetchResult
}

internal class GitHubPlaylistClient(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun fetchPlaylists(
        config: GitHubRepoConfig,
        token: String,
        etag: String?,
    ): GitHubFetchResult = withContext(ioDispatcher) {
        validateGitHubConfig(config.owner, config.repo, config.path)?.let {
            throw GitHubSyncException(it)
        }
        validateGitHubToken(token)?.let { throw GitHubSyncException(it) }
        val url = buildGitHubContentsUrl(config)
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw GitHubSyncException(
                message = "URL GitHub tidak valid.",
                exceptionClass = e.javaClass.simpleName.ifBlank { e.javaClass.name },
                cause = e,
            )
        }
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/vnd.github.raw+json")
        connection.setRequestProperty("Authorization", "Bearer ${token.trim()}")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("User-Agent", "IptvPlayer/2.0")
        if (!etag.isNullOrBlank()) {
            connection.setRequestProperty("If-None-Match", etag)
        }
        try {
            val status = connection.responseCode
            val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { reader ->
                    val builder = StringBuilder()
                    val buffer = CharArray(4096)
                    var total = 0
                    while (true) {
                        val read = reader.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_RESPONSE_CHARS) {
                            throw GitHubSyncException("Isi file playlist terlalu besar.")
                        }
                        builder.append(buffer, 0, read)
                    }
                    builder.toString()
                }
                .orEmpty()
            when (status) {
                304 -> GitHubFetchResult.NotModified
                200 -> {
                    val etag = connection.getHeaderField("ETag")
                    if (isM3uGitHubPlaylist(config.path, body)) {
                        val entry = buildGitHubLocalM3uPlaylist(config, body)
                            ?: throw GitHubSyncException(
                                "File M3U tidak berisi channel yang valid.",
                                httpStatus = status,
                            )
                        GitHubFetchResult.Updated(
                            playlists = listOf(entry),
                            etag = etag,
                            localM3uContent = mapOf(entry.id to body),
                        )
                    } else {
                        val playlists = parseGitHubPlaylists(body)
                            ?: throw GitHubSyncException(
                                "Format playlist.json tidak valid. Harus array JSON [{id,name,url}].",
                                httpStatus = status,
                            )
                        GitHubFetchResult.Updated(playlists, etag)
                    }
                }
                401 -> throw GitHubSyncException(
                    "Token GitHub ditolak (HTTP 401). Periksa token read-only.",
                    httpStatus = status,
                )
                403 -> throw GitHubSyncException(
                    "Akses GitHub ditolak atau rate limit habis (HTTP 403).",
                    httpStatus = status,
                )
                404 -> throw GitHubSyncException(
                    "Repo atau path file playlist tidak ditemukan, atau token tidak punya akses (HTTP 404).",
                    httpStatus = status,
                )
                else -> throw GitHubSyncException(
                    "GitHub mengembalikan HTTP $status.",
                    httpStatus = status,
                )
            }
        } catch (e: GitHubSyncException) {
            throw e
        } catch (e: IOException) {
            throw GitHubSyncException(
                message = "Tidak dapat terhubung ke GitHub. Periksa koneksi.",
                exceptionClass = e.javaClass.simpleName.ifBlank { e.javaClass.name },
                cause = e,
            )
        } catch (e: RuntimeException) {
            throw GitHubSyncException(
                message = "Permintaan ke GitHub gagal.",
                exceptionClass = e.javaClass.simpleName.ifBlank { e.javaClass.name },
                cause = e,
            )
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val MAX_RESPONSE_CHARS = 2 * 1024 * 1024
    }
}

data class GitHubSyncState(
    val configured: Boolean = false,
    val owner: String? = null,
    val repo: String? = null,
    val path: String? = null,
    val hasToken: Boolean = false,
    val syncing: Boolean = false,
    val lastSuccessAt: Long? = null,
    val lastError: String? = null,
)

internal class GitHubSyncManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val storage = PlaylistStorage(appContext)
    private val client = GitHubPlaylistClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var loopJob: Job? = null

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<GitHubSyncState> = _state

    private val _playlistUpdates = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val playlistUpdates: SharedFlow<Int> = _playlistUpdates

    private fun initialState(syncing: Boolean = false): GitHubSyncState {
        val config = storage.getGitHubConfig()
        return GitHubSyncState(
            configured = config != null && storage.getGitHubToken() != null,
            owner = config?.owner,
            repo = config?.repo,
            path = config?.path,
            hasToken = storage.getGitHubToken() != null,
            syncing = syncing,
            lastSuccessAt = storage.getGitHubLastSuccessAt(),
            lastError = storage.getGitHubLastError(),
        )
    }

    fun ensureStarted() {
        if (storage.getGitHubConfig() != null && storage.getGitHubToken() != null) {
            startLoop(immediate = true)
        } else {
            _state.value = initialState()
        }
    }

    fun onConfigChanged() {
        loopJob?.cancel()
        loopJob = null
        if (storage.getGitHubConfig() != null && storage.getGitHubToken() != null) {
            startLoop(immediate = true)
        } else {
            _state.value = initialState()
        }
    }

    fun clearConfig() {
        loopJob?.cancel()
        loopJob = null
        storage.clearGitHubConfig()
        _state.value = initialState()
    }

    fun syncNow() {
        if (storage.getGitHubConfig() == null || storage.getGitHubToken() == null) return
        scope.launch { syncOnce() }
    }

    private fun startLoop(immediate: Boolean) {
        loopJob?.cancel()
        loopJob = scope.launch {
            var first = immediate
            while (isActive) {
                if (!first) delay(POLL_INTERVAL_MS)
                first = false
                syncOnce()
            }
        }
    }

    internal suspend fun syncOnce() = mutex.withLock {
        withContext(Dispatchers.IO) {
            val config = storage.getGitHubConfig() ?: return@withContext
            val token = storage.getGitHubToken()
            if (token.isNullOrBlank()) return@withContext
            _state.value = _state.value.copy(
                configured = true,
                owner = config.owner,
                repo = config.repo,
                path = config.path,
                hasToken = true,
                syncing = true,
            )
            try {
                when (val result = client.fetchPlaylists(config, token, storage.getGitHubEtag())) {
                    is GitHubFetchResult.NotModified -> {
                        val now = System.currentTimeMillis()
                        storage.saveGitHubSyncSuccess(now)
                        _state.value = _state.value.copy(
                            syncing = false,
                            lastSuccessAt = now,
                            lastError = null,
                        )
                    }
                    is GitHubFetchResult.Updated -> {
                        val merge = storage.applyGitHubPlaylists(
                            result.playlists,
                            result.etag,
                            result.localM3uContent,
                        )
                        val now = System.currentTimeMillis()
                        _state.value = _state.value.copy(
                            syncing = false,
                            lastSuccessAt = now,
                            lastError = null,
                        )
                        _playlistUpdates.tryEmit(merge.playlists.size)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = formatGitHubFailure("Sinkron GitHub gagal", e, token)
                Log.w("GitHubSyncManager", message)
                storage.saveGitHubSyncError(message)
                _state.value = _state.value.copy(syncing = false, lastError = message)
            }
        }
    }

    companion object {
        const val POLL_INTERVAL_MS = 15 * 60 * 1000L

        @Volatile
        private var instance: GitHubSyncManager? = null

        fun get(context: Context): GitHubSyncManager =
            instance ?: synchronized(this) {
                instance ?: GitHubSyncManager(context).also { instance = it }
            }
    }
}
