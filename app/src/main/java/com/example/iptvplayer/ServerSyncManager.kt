package com.example.iptvplayer

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.withContext

data class ServerSyncState(
    val paired: Boolean = false,
    val serverUrl: String? = null,
    val version: Int = 0,
    val lastSuccessAt: Long? = null,
    val lastError: String? = null,
    val revoked: Boolean = false,
)

internal class ServerSyncManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val storage = PlaylistStorage(appContext)
    private val client = ServerClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<ServerSyncState> = _state

    private val _playlistUpdates = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val playlistUpdates: SharedFlow<Int> = _playlistUpdates

    private fun initialState(): ServerSyncState = ServerSyncState(
        paired = !storage.getDeviceToken().isNullOrBlank(),
        serverUrl = storage.getServerUrl(),
        version = storage.getSettingsVersion(),
    )

    fun ensureStarted() {
        val token = storage.getDeviceToken()
        if (!token.isNullOrBlank()) {
            startLoop(immediate = true)
        } else {
            _state.value = initialState()
        }
    }

    fun onPaired(serverUrl: String, token: String, deviceId: String) {
        storage.saveDeviceSession(serverUrl, token, deviceId)
        _state.value = initialState().copy(paired = true, revoked = false)
        startLoop(immediate = true)
    }

    fun clearLocalSession() {
        loopJob?.cancel()
        loopJob = null
        storage.clearDeviceToken()
        _state.value = initialState().copy(paired = false, revoked = false)
    }

    fun startLoop(immediate: Boolean) {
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

    fun syncNow() {
        val token = storage.getDeviceToken()
        if (token.isNullOrBlank()) return
        scope.launch {
            syncOnce()
            // Keep the periodic loop aligned with the manual sync.
            if (loopJob?.isActive != true) startLoop(immediate = false)
        }
    }

    internal suspend fun syncOnce() = withContext(Dispatchers.IO) {
        val token = storage.getDeviceToken()
        val serverUrl = storage.getServerUrl()
        if (token.isNullOrBlank() || serverUrl.isNullOrBlank()) return@withContext
        try {
            val result = client.fetchSettings(serverUrl, token, storage.getSettingsVersion())
            when (result) {
                is SettingsFetchResult.NotModified -> {
                    _state.value = _state.value.copy(
                        paired = true,
                        serverUrl = serverUrl,
                        version = storage.getSettingsVersion(),
                        lastSuccessAt = System.currentTimeMillis(),
                        lastError = null,
                        revoked = false,
                    )
                }
                is SettingsFetchResult.Updated -> {
                    val merge = storage.applyServerPlaylists(
                        serverPlaylists = result.settings.playlists,
                        version = result.settings.version,
                        snapshotJson = result.rawJson,
                    )
                    _state.value = _state.value.copy(
                        paired = true,
                        serverUrl = serverUrl,
                        version = result.settings.version,
                        lastSuccessAt = System.currentTimeMillis(),
                        lastError = null,
                        revoked = false,
                    )
                    _playlistUpdates.tryEmit(merge.playlists.size)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServerUnauthorizedException) {
            Log.w("ServerSyncManager", "Sinkron gagal: HTTP 401, token device dicabut/ditolak.")
            storage.clearDeviceToken()
            loopJob?.cancel()
            loopJob = null
            _state.value = initialState().copy(paired = false, revoked = true, lastError = null)
        } catch (e: Exception) {
            // Offline or server down: keep local playlists and token, retry next cycle.
            val message = formatServerFailure("Sinkron gagal", e)
            Log.w("ServerSyncManager", message)
            _state.value = _state.value.copy(
                paired = true,
                serverUrl = serverUrl,
                version = storage.getSettingsVersion(),
                lastError = message,
            )
        }
    }

    companion object {
        const val POLL_INTERVAL_MS = 60_000L

        @Volatile
        private var instance: ServerSyncManager? = null

        fun get(context: Context): ServerSyncManager =
            instance ?: synchronized(this) {
                instance ?: ServerSyncManager(context).also { instance = it }
            }
    }
}
