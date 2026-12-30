package com.example.iptvplayer

import android.content.Context
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlayerScreen(
    channel: Channel,
    channelNumber: Int,
    channelCount: Int,
    storage: PlaylistStorage,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onBackToList: () -> Unit,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val controlsFocusRequester = remember { FocusRequester() }
    val rootFocusRequester = remember { FocusRequester() }
    val errorRetryFocusRequester = remember { FocusRequester() }

    val initialVolumeGain = remember { storage.getPlayerVolumeGain() }
    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .build()
            .apply { volume = initialVolumeGain }
    }
    var volumeGain by remember { mutableStateOf(initialVolumeGain) }
    var volumeOverlayVisible by remember { mutableStateOf(false) }
    var volumeOverlayTick by remember { mutableIntStateOf(0) }
    var playerError by remember { mutableStateOf<PlayerErrorDetails?>(null) }
    var videoScaleMode by remember { mutableStateOf(storage.getVideoScaleMode()) }
    var videoResolution by remember { mutableStateOf<String?>(null) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var isPlaying by remember { mutableStateOf(false) }
    var retryCount by remember { mutableIntStateOf(0) }
    var reconnectMessage by remember { mutableStateOf<String?>(null) }
    var retryWaitJob by remember { mutableStateOf<Job?>(null) }
    var pendingLiveSeek by remember { mutableStateOf(false) }

    var controlsVisible by remember { mutableStateOf(true) }
    var controlsTick by remember { mutableIntStateOf(0) }

    fun showControls() {
        controlsVisible = true
        controlsTick += 1
    }

    fun toggleControls() {
        if (controlsVisible) {
            controlsVisible = false
        } else {
            showControls()
        }
    }

    fun keepControlsAlive() {
        if (controlsVisible) {
            controlsTick += 1
        }
    }

    fun showVolumeOverlay() {
        volumeOverlayVisible = true
        volumeOverlayTick += 1
    }

    val mediaSourceFactory: MediaSource.Factory = remember(
        context,
        channel.id,
        channel.url,
        channel.userAgent,
        channel.referer,
        channel.headers,
        channel.drm,
    ) {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(channel.userAgent ?: DEFAULT_PLAYER_USER_AGENT)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val headerReferer = channel.headers.entries
            .firstOrNull { it.key.equals("Referer", ignoreCase = true) }
            ?.value
        val requestHeaders = channel.headers
            .filterKeys {
                !it.equals("User-Agent", ignoreCase = true) &&
                    !it.equals("Referer", ignoreCase = true)
            }
            .toMutableMap()
        (channel.referer ?: headerReferer)?.let { referer ->
            requestHeaders["Referer"] = referer
        }
        if (requestHeaders.isNotEmpty()) {
            httpDataSourceFactory.setDefaultRequestProperties(requestHeaders)
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
        val clearKey = channel.drm?.clearKey
        val clearKeyFactory = if (channel.drm?.isClearKey == true && clearKey != null) {
            buildClearKeyDashSourceFactory(dataSourceFactory, clearKey)
        } else {
            null
        }
        clearKeyFactory ?: DefaultMediaSourceFactory(dataSourceFactory, DefaultExtractorsFactory())
    }

    fun cancelRetryWait() {
        retryWaitJob?.cancel()
        retryWaitJob = null
    }

    fun loadCurrentMedia(seekToLive: Boolean) {
        pendingLiveSeek = seekToLive
        val mediaItem = buildPlayerMediaItem(channel)
        if (channel.drm != null) {
            Log.d("PlayerScreen", "DRM aktif untuk channel id=${channel.id}")
        }
        exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        if (seekToLive) {
            exoPlayer.seekToDefaultPosition()
        }
    }

    fun showFatalError(details: PlayerErrorDetails) {
        cancelRetryWait()
        reconnectMessage = null
        pendingLiveSeek = false
        val clearKeyChannel = channel.drm?.isClearKey == true
        val withDrmSupport = when {
            clearKeyChannel -> details.copy(
                widevineSupport = details.widevineSupport ?: detectClearKeyCapability(),
                drmSupportLabel = "ClearKey",
            )

            details.widevineSupport == null ->
                details.copy(widevineSupport = detectWidevineCapability())

            else -> details
        }
        val withHint = if (
            clearKeyChannel &&
            withDrmSupport.cause.isNotBlank() &&
            withDrmSupport.errorCodeName.startsWith("ERROR_CODE_DRM")
        ) {
            withDrmSupport.copy(
                cause = withDrmSupport.cause +
                    " • Kunci ClearKey mungkin kedaluwarsa; perbarui playlist atau isi manual.",
            )
        } else {
            withDrmSupport
        }
        playerError = withHint
        exoPlayer.stop()
    }

    fun scheduleReconnect(details: PlayerErrorDetails?) {
        if (retryWaitJob?.isActive == true) return
        if (retryCount >= MAX_RECONNECT_ATTEMPTS) {
            showFatalError(details ?: bufferingTimeoutDetails(channel.url))
            return
        }

        retryCount += 1
        val attempt = retryCount
        playerError = null
        reconnectMessage = "Menyambung ulang… ($attempt/$MAX_RECONNECT_ATTEMPTS)"
        Log.d(
            "PlayerScreen",
            "Menjadwalkan reconnect attempt $attempt/$MAX_RECONNECT_ATTEMPTS " +
                "setelah ${retryDelayMs(attempt)} ms",
        )
        retryWaitJob = scope.launch {
            delay(retryDelayMs(attempt))
            retryWaitJob = null
            Log.d("PlayerScreen", "Reconnect attempt $attempt/$MAX_RECONNECT_ATTEMPTS dijalankan")
            loadCurrentMedia(seekToLive = true)
        }
    }

    fun retryImmediatelyIfWaiting() {
        val job = retryWaitJob ?: return
        if (!job.isActive) return
        job.cancel()
        retryWaitJob = null
        Log.d("PlayerScreen", "Jaringan kembali, mencoba reconnect sekarang juga")
        loadCurrentMedia(seekToLive = true)
    }

    fun manualRetry() {
        cancelRetryWait()
        retryCount = 0
        reconnectMessage = null
        playerError = null
        pendingLiveSeek = false
        showControls()
        Log.d("PlayerScreen", "Coba lagi manual")
        loadCurrentMedia(seekToLive = true)
    }

    fun adjustVolume(raise: Boolean) {
        val manager = audioManager ?: return
        val systemVolume: Int
        val maxVolume: Int
        val minAudibleVolume: Int
        try {
            systemVolume = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            maxVolume = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            minAudibleVolume = minAudibleSystemVolume(manager)
        } catch (e: Exception) {
            Log.w("PlayerScreen", "Gagal membaca volume media", e)
            return
        }

        val step = computePlaybackVolumeStep(
            raise = raise,
            systemVolume = systemVolume,
            minAudibleVolume = minAudibleVolume,
            maxVolume = maxVolume,
            gain = volumeGain,
        )
        val gainChanged = step.gain != volumeGain
        if (gainChanged) {
            volumeGain = step.gain
            exoPlayer.volume = step.gain
            storage.savePlayerVolumeGain(step.gain)
            Log.d(
                "PlayerScreen",
                "Volume gain=${PlayerVolumeGain.percent(step.gain)}% (${step.gain})",
            )
        }

        val systemChanged = when (step.systemAction) {
            VolumeSystemAction.RAISE ->
                adjustSystemMediaVolume(manager, AudioManager.ADJUST_RAISE)

            VolumeSystemAction.LOWER ->
                adjustSystemMediaVolume(manager, AudioManager.ADJUST_LOWER)

            VolumeSystemAction.NONE -> false
        }
        if (gainChanged || (systemChanged && PlayerVolumeGain.isReduced(volumeGain))) {
            showVolumeOverlay()
        }
        if (controlsVisible) {
            keepControlsAlive()
        }
    }

    fun handlePlayerError(details: PlayerErrorDetails) {
        if (details.httpStatus in PERMANENT_HTTP_STATUSES) {
            Log.w("PlayerScreen", "HTTP ${details.httpStatus} tidak di-retry otomatis")
            showFatalError(details)
            return
        }
        if (retryWaitJob?.isActive == true) return
        if (retryCount >= MAX_RECONNECT_ATTEMPTS) {
            showFatalError(details)
        } else {
            scheduleReconnect(details)
        }
    }

    // Layar tetap menyala selama halaman pemutar aktif.
    DisposableEffect(view) {
        val previousKeepScreenOn = view.keepScreenOn
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = previousKeepScreenOn
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> exoPlayer.playWhenReady = true
                Lifecycle.Event.ON_STOP -> exoPlayer.playWhenReady = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    DisposableEffect(exoPlayer, channel.id, channel.url, channel.userAgent, channel.referer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val details = buildPlayerErrorDetails(
                    errorCodeName = error.errorCodeName,
                    causes = generateSequence<Throwable>(error) { it.cause }.toList(),
                    url = channel.url,
                )
                Log.w(
                    "PlayerScreen",
                    "Error pemutaran: code=${details.errorCodeName}, status=${details.httpStatus}, " +
                        "host=${details.host}, penyebab=${details.cause}",
                )
                handlePlayerError(details)
            }

            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                if (state == Player.STATE_READY) {
                    playerError = null
                    reconnectMessage = null
                    if (pendingLiveSeek) {
                        pendingLiveSeek = false
                        if (exoPlayer.isCurrentMediaItemLive) {
                            exoPlayer.seekToDefaultPosition()
                            Log.d("PlayerScreen", "Live: lompat ke posisi live")
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val rotated = videoSize.unappliedRotationDegrees % 180 == 90
                val width = if (rotated) videoSize.height else videoSize.width
                val height = if (rotated) videoSize.width else videoSize.height
                videoResolution = formatVideoResolution(width, height)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    LaunchedEffect(
        exoPlayer,
        channel.id,
        channel.url,
        channel.userAgent,
        channel.referer,
        channel.drm,
    ) {
        Log.d("PlayerScreen", "Menyiapkan pemutaran channel id=${channel.id}, nama=${channel.name}")
        cancelRetryWait()
        retryCount = 0
        reconnectMessage = null
        playerError = null
        videoResolution = null
        pendingLiveSeek = false
        playbackState = Player.STATE_IDLE
        isPlaying = false
        loadCurrentMedia(seekToLive = false)
    }

    // Overlay nama channel dan tombol hilang otomatis setelah 4 detik.
    LaunchedEffect(controlsVisible, controlsTick) {
        if (controlsVisible) {
            delay(OVERLAY_AUTO_HIDE_MS)
            controlsVisible = false
        }
    }

    LaunchedEffect(volumeOverlayVisible, volumeOverlayTick) {
        if (volumeOverlayVisible) {
            delay(VOLUME_OVERLAY_AUTO_HIDE_MS)
            volumeOverlayVisible = false
        }
    }

    // Fokus diarahkan ke tombol Coba lagi saat error, ke tombol overlay saat tampil,
    // atau ke root saat overlay tersembunyi.
    val hasPlayerError = playerError != null
    LaunchedEffect(controlsVisible, hasPlayerError) {
        withFrameNanos { }
        when {
            hasPlayerError -> errorRetryFocusRequester.requestFocusSafely()
            controlsVisible -> controlsFocusRequester.requestFocusSafely()
            else -> rootFocusRequester.requestFocusSafely()
        }
    }

    // Reset hitungan reconnect hanya setelah playback benar-benar stabil.
    LaunchedEffect(playbackState, isPlaying, channel.id) {
        if (playbackState == Player.STATE_READY && isPlaying) {
            delay(STABLE_PLAYBACK_MS)
            retryCount = 0
            reconnectMessage = null
            Log.d("PlayerScreen", "Playback stabil, hitungan reconnect direset")
        }
    }

    // Deteksi buffering terus-menerus lebih dari 10 detik.
    LaunchedEffect(exoPlayer, channel.id) {
        var bufferingSince: Long? = null
        while (true) {
            delay(BUFFERING_POLL_MS)
            val waitingRetry = retryWaitJob?.isActive == true
            val buffering = exoPlayer.playbackState == Player.STATE_BUFFERING
            if (buffering && playerError == null && !waitingRetry) {
                val now = SystemClock.elapsedRealtime()
                if (bufferingSince == null) {
                    bufferingSince = now
                } else if (now - bufferingSince >= BUFFERING_TIMEOUT_MS) {
                    bufferingSince = null
                    Log.d("PlayerScreen", "Buffering lebih dari 10 detik, coba reconnect")
                    handlePlayerError(bufferingTimeoutDetails(channel.url))
                }
            } else {
                bufferingSince = null
            }
        }
    }

    // Saat koneksi kembali, jangan tunggu jeda backoff: langsung coba lagi.
    DisposableEffect(context, channel.id) {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val mainHandler = Handler(Looper.getMainLooper())
        var disposed = false
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (disposed) return
                mainHandler.post {
                    if (!disposed) {
                        retryImmediatelyIfWaiting()
                    }
                }
            }
        }
        try {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        } catch (e: Exception) {
            Log.w("PlayerScreen", "Gagal mendaftarkan NetworkCallback", e)
        }
        onDispose {
            disposed = true
            try {
                connectivityManager?.unregisterNetworkCallback(callback)
            } catch (e: Exception) {
                // Abaikan jika callback belum terdaftar.
            }
        }
    }

    BackHandler {
        if (controlsVisible) {
            controlsVisible = false
        } else {
            onBackToList()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else if (event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_VOLUME_UP) {
                    adjustVolume(raise = true)
                    true
                } else if (event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_VOLUME_DOWN) {
                    adjustVolume(raise = false)
                    true
                } else if (event.nativeKeyEvent.repeatCount != 0) {
                    false
                } else {
                    if (controlsVisible) {
                        keepControlsAlive()
                    }
                    when (event.key) {
                        Key.DirectionUp -> {
                            onPrevious()
                            true
                        }

                        Key.DirectionDown -> {
                            onNext()
                            true
                        }

                        Key.DirectionLeft,
                        Key.DirectionRight -> {
                            if (!controlsVisible && playerError == null) {
                                adjustVolume(raise = event.key == Key.DirectionRight)
                                true
                            } else {
                                false
                            }
                        }

                        Key.DirectionCenter,
                        Key.Enter,
                        Key.NumPadEnter -> {
                            if (!controlsVisible && playerError == null) {
                                showControls()
                                true
                            } else {
                                false
                            }
                        }

                        else -> false
                    }
                }
            }
            .focusable(),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { playerViewContext ->
                PlayerView(playerViewContext).apply {
                    setPlayer(exoPlayer)
                    setUseController(false)
                    setResizeMode(videoScaleMode.resizeMode)
                    setShutterBackgroundColor(AndroidColor.BLACK)
                }
            },
            update = { playerView ->
                playerView.setResizeMode(videoScaleMode.resizeMode)
            },
        )

        // Lapisan transparan: sekali ketuk untuk tampilkan/sembunyikan overlay.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(controlsVisible) {
                    detectTapGestures(onTap = { toggleControls() })
                },
        )

        // Overlay memakai kanvas desain TV 960x540dp yang diskalakan proporsional.
        ScaledTvCanvas(
            modifier = Modifier.fillMaxSize(),
            backgroundColor = null,
        ) {
            playerError?.let { error ->
                val errorCardShape = RoundedCornerShape(TvDimens.CardRadius)
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                        .padding(top = 72.dp, bottom = 108.dp)
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .background(Color(0xE6131823), errorCardShape)
                        .border(
                            TvDimens.BorderWidth,
                            IptvColors.Error,
                            errorCardShape,
                        )
                        .padding(horizontal = TvDimens.CardPadding, vertical = 16.dp),
                ) {
                    Text(
                        text = "Pemutaran gagal",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = IptvColors.ErrorSoft,
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        PlayerErrorRow(label = "Error code", value = error.errorCodeName)
                        PlayerErrorRow(label = "Penyebab", value = error.cause)
                        PlayerErrorRow(label = "HTTP status", value = error.httpStatus?.toString() ?: "-")
                        PlayerErrorRow(label = error.drmSupportLabel, value = error.widevineSupport ?: "-")
                        PlayerErrorRow(label = "Host", value = error.host)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(TvDimens.HairlineBorderWidth)
                            .background(IptvColors.OutlineVariant),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TvButton(
                            text = "Coba lagi",
                            onClick = { manualRetry() },
                            modifier = Modifier.focusRequester(errorRetryFocusRequester),
                            primary = true,
                        )
                    }
                }
            }

            reconnectMessage?.let { message ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (controlsVisible) 72.dp else 18.dp)
                        .background(Color(0xE6131823), RoundedCornerShape(TvDimens.CardRadius))
                        .border(
                            TvDimens.BorderWidth,
                            IptvColors.Accent,
                            RoundedCornerShape(TvDimens.CardRadius),
                        )
                        .padding(horizontal = 15.dp, vertical = 7.5.dp),
                ) {
                    Text(
                        text = message,
                        fontSize = TvDimens.BodyFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                }
            }

            if (volumeOverlayVisible) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 18.dp, end = 24.dp)
                        .background(Color(0xE6131823), RoundedCornerShape(TvDimens.CardRadius))
                        .border(
                            TvDimens.BorderWidth,
                            IptvColors.Accent,
                            RoundedCornerShape(TvDimens.CardRadius),
                        )
                        .padding(horizontal = 15.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = if (PlayerVolumeGain.isReduced(volumeGain)) {
                            "Volume rendah ${PlayerVolumeGain.percent(volumeGain)}%"
                        } else {
                            "Volume normal"
                        },
                        fontSize = TvDimens.BodyFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(140.dp)
                            .height(6.dp)
                            .background(IptvColors.OutlineVariant, RoundedCornerShape(3.dp)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(volumeGain.coerceIn(0f, 1f))
                                .height(6.dp)
                                .background(IptvColors.Accent, RoundedCornerShape(3.dp)),
                        )
                    }
                }
            }

            if (controlsVisible) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xCC0B0E14), Color(0x000B0E14)),
                            ),
                        )
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                ) {
                    Text(
                        text = channel.name,
                        fontSize = TvDimens.PlayerTitleFontSize,
                        fontWeight = FontWeight.Bold,
                        color = IptvColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${channel.category}  •  Channel $channelNumber dari $channelCount",
                        fontSize = TvDimens.HeaderSubtitleFontSize,
                        color = IptvColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(videoResolution ?: "Resolusi: —")
                            if (PlayerVolumeGain.isReduced(volumeGain)) {
                                append("  •  Volume rendah ${PlayerVolumeGain.percent(volumeGain)}%")
                            }
                        },
                        fontSize = TvDimens.BodyFontSize,
                        color = IptvColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val canSwitchChannel = channelCount > 1
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x000B0E14), Color(0xE60B0E14)),
                            ),
                        )
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Atas / Bawah: ganti channel • OK: kontrol • Kiri / Kanan: volume saat kontrol tertutup",
                        fontSize = TvDimens.PlayerHintFontSize,
                        color = IptvColors.TextMuted,
                    )
                    Spacer(Modifier.height(9.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            12.dp,
                            Alignment.CenterHorizontally,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            text = "▲ Sebelumnya",
                            onClick = {
                                onPrevious()
                                keepControlsAlive()
                            },
                            enabled = canSwitchChannel,
                        )

                        TvButton(
                            text = "Daftar Channel",
                            onClick = onBackToList,
                            modifier = Modifier.focusRequester(controlsFocusRequester),
                            primary = true,
                        )

                        TvButton(
                            text = "Berikutnya ▼",
                            onClick = {
                                onNext()
                                keepControlsAlive()
                            },
                            enabled = canSwitchChannel,
                        )

                        TvButton(
                            text = "Ukuran: ${videoScaleMode.label}",
                            onClick = {
                                val nextMode = videoScaleMode.next()
                                videoScaleMode = nextMode
                                storage.saveVideoScaleMode(nextMode)
                                Log.d("PlayerScreen", "Ukuran video: ${nextMode.label}")
                                keepControlsAlive()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerErrorRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            modifier = Modifier.width(92.dp),
            fontSize = TvDimens.BodyFontSize,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = IptvColors.ErrorSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            fontSize = TvDimens.BodyFontSize,
            lineHeight = 16.sp,
            color = IptvColors.TextPrimary,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun retryDelayMs(attempt: Int): Long = when (attempt) {
    1 -> 2_000L
    2 -> 4_000L
    else -> 8_000L
}

private fun buildPlayerMediaItem(channel: Channel): MediaItem {
    val builder = MediaItem.Builder().setUri(channel.url)
    val drm = channel.drm
    if (drm != null) {
        when {
            drm.isWidevine && isSupportedLicenseUrl(drm.licenseUrl) -> {
                val drmBuilder = MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                    .setLicenseUri(drm.licenseUrl)
                    .setForceDefaultLicenseUri(true)
                if (drm.headers.isNotEmpty()) {
                    drmBuilder.setLicenseRequestHeaders(drm.headers)
                }
                builder.setDrmConfiguration(drmBuilder.build())
            }

            drm.isClearKey && drm.clearKey.isNullOrBlank() && isSupportedLicenseUrl(drm.licenseUrl) -> {
                val drmBuilder = MediaItem.DrmConfiguration.Builder(C.CLEARKEY_UUID)
                    .setLicenseUri(drm.licenseUrl)
                    .setForceDefaultLicenseUri(true)
                if (drm.headers.isNotEmpty()) {
                    drmBuilder.setLicenseRequestHeaders(drm.headers)
                }
                builder.setDrmConfiguration(drmBuilder.build())
            }
        }
    }
    return builder.build()
}

private fun bufferingTimeoutDetails(url: String): PlayerErrorDetails = PlayerErrorDetails(
    errorCodeName = "ERROR_CODE_TIMEOUT",
    cause = "Buffering lebih dari 10 detik",
    httpStatus = null,
    host = extractHost(url),
)

private fun minAudibleSystemVolume(audioManager: AudioManager): Int {
    val streamMin = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
    } else {
        0
    }
    return lowestAudibleSystemVolume(streamMin)
}

private fun adjustSystemMediaVolume(audioManager: AudioManager, direction: Int): Boolean = try {
    audioManager.adjustStreamVolume(
        AudioManager.STREAM_MUSIC,
        direction,
        AudioManager.FLAG_SHOW_UI,
    )
    true
} catch (e: Exception) {
    Log.w("PlayerScreen", "Gagal mengubah volume media", e)
    false
}

private val PERMANENT_HTTP_STATUSES = setOf(401, 403, 404)

private const val MAX_RECONNECT_ATTEMPTS = 5
private const val BUFFERING_TIMEOUT_MS = 10_000L
private const val BUFFERING_POLL_MS = 500L
private const val STABLE_PLAYBACK_MS = 10_000L
private const val OVERLAY_AUTO_HIDE_MS = 4_000L
private const val VOLUME_OVERLAY_AUTO_HIDE_MS = 1_800L
private const val DEFAULT_PLAYER_USER_AGENT = "IptvPlayer/2.0"
