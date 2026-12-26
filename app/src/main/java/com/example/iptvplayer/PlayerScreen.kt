package com.example.iptvplayer

import android.graphics.Color as AndroidColor
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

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
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controlsFocusRequester = remember { FocusRequester() }
    val rootFocusRequester = remember { FocusRequester() }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }
    var playerError by remember { mutableStateOf<PlayerErrorDetails?>(null) }
    var videoScaleMode by remember { mutableStateOf(storage.getVideoScaleMode()) }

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
                playerError = details
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    playerError = null
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    LaunchedEffect(exoPlayer, channel.id, channel.url, channel.userAgent, channel.referer) {
        Log.d("PlayerScreen", "Menyiapkan pemutaran channel id=${channel.id}, nama=${channel.name}")
        playerError = null
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(channel.userAgent ?: DEFAULT_PLAYER_USER_AGENT)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        channel.referer?.let { referer ->
            httpDataSourceFactory.setDefaultRequestProperties(mapOf("Referer" to referer))
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(
            dataSourceFactory,
            DefaultExtractorsFactory(),
        )
        exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(MediaItem.fromUri(channel.url)))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Overlay nama channel dan tombol hilang otomatis setelah 4 detik.
    LaunchedEffect(controlsVisible, controlsTick) {
        if (controlsVisible) {
            delay(OVERLAY_AUTO_HIDE_MS)
            controlsVisible = false
        }
    }

    // Fokus diarahkan ke tombol saat overlay tampil, atau ke root saat overlay tersembunyi
    // supaya tombol OK dan atas/bawah remote tetap tertangkap.
    LaunchedEffect(controlsVisible) {
        withFrameNanos { }
        if (controlsVisible) {
            controlsFocusRequester.requestFocus()
        } else {
            rootFocusRequester.requestFocus()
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
                if (event.type != KeyEventType.KeyDown || event.nativeKeyEvent.repeatCount != 0) {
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

                        Key.DirectionCenter,
                        Key.Enter,
                        Key.NumPadEnter -> {
                            if (!controlsVisible) {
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

        playerError?.let { error ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .padding(top = 104.dp, bottom = 160.dp)
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .background(Color(0xE6131823), RoundedCornerShape(16.dp))
                    .border(2.dp, IptvColors.Error, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                Text(
                    text = "Pemutaran gagal",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.ErrorSoft,
                )
                Spacer(Modifier.height(12.dp))
                PlayerErrorRow(label = "Error code", value = error.errorCodeName)
                PlayerErrorRow(label = "Penyebab", value = error.cause)
                PlayerErrorRow(label = "HTTP status", value = error.httpStatus?.toString() ?: "-")
                PlayerErrorRow(label = "Host", value = error.host)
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
                    .padding(horizontal = 32.dp, vertical = 24.dp),
            ) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${channel.category}  •  Channel $channelNumber dari $channelCount",
                    style = MaterialTheme.typography.bodyMedium,
                    color = IptvColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x000B0E14), Color(0xE60B0E14)),
                        ),
                    )
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Atas / Bawah: ganti channel • OK: tampilkan kontrol",
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 14.sp,
                    color = IptvColors.TextMuted,
                )
                Spacer(Modifier.height(12.dp))
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val compact = maxWidth < 640.dp
                    val canSwitchChannel = channelCount > 1

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            if (compact) 8.dp else 16.dp,
                            Alignment.CenterHorizontally,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val controlModifier = if (compact) Modifier.weight(1f) else Modifier

                        TvButton(
                            text = if (compact) "‹" else "▲ Sebelumnya",
                            onClick = {
                                onPrevious()
                                keepControlsAlive()
                            },
                            enabled = canSwitchChannel,
                            modifier = controlModifier,
                            compact = compact,
                        )

                        TvButton(
                            text = if (compact) "Daftar" else "Daftar Channel",
                            onClick = onBackToList,
                            modifier = controlModifier.focusRequester(controlsFocusRequester),
                            primary = true,
                            compact = compact,
                        )

                        TvButton(
                            text = if (compact) "›" else "Berikutnya ▼",
                            onClick = {
                                onNext()
                                keepControlsAlive()
                            },
                            enabled = canSwitchChannel,
                            modifier = controlModifier,
                            compact = compact,
                        )

                        TvButton(
                            text = if (compact) videoScaleMode.label else "Ukuran: ${videoScaleMode.label}",
                            onClick = {
                                val nextMode = videoScaleMode.next()
                                videoScaleMode = nextMode
                                storage.saveVideoScaleMode(nextMode)
                                Log.d("PlayerScreen", "Ukuran video: ${nextMode.label}")
                                keepControlsAlive()
                            },
                            modifier = controlModifier,
                            compact = compact,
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
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            modifier = Modifier.width(112.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = IptvColors.ErrorSoft,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = IptvColors.TextPrimary,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val DEFAULT_PLAYER_USER_AGENT = "IptvPlayer/2.0"
private const val OVERLAY_AUTO_HIDE_MS = 4_000L
