package com.example.iptvplayer

import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text

@Composable
fun PlayerScreen(
    channel: Channel,
    channelNumber: Int,
    channelCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onBackToList: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controlsFocusRequester = remember { FocusRequester() }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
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

    LaunchedEffect(exoPlayer, channel.id, channel.url) {
        exoPlayer.setMediaItem(MediaItem.fromUri(channel.url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(Unit) {
        controlsFocusRequester.requestFocus()
    }

    BackHandler {
        onBackToList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.nativeKeyEvent.repeatCount != 0) {
                    false
                } else {
                    when (event.key) {
                        Key.DirectionUp -> {
                            onPrevious()
                            true
                        }

                        Key.DirectionDown -> {
                            onNext()
                            true
                        }

                        else -> false
                    }
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { playerViewContext ->
                PlayerView(playerViewContext).apply {
                    setPlayer(exoPlayer)
                    setUseController(false)
                    setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                    setShutterBackgroundColor(AndroidColor.BLACK)
                }
            },
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xCC000000), Color(0x00000000)),
                    ),
                )
                .padding(horizontal = 32.dp, vertical = 24.dp),
        ) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${channel.category}  •  Channel $channelNumber dari $channelCount",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFE2E8F0),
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
                        listOf(Color(0x00000000), Color(0xE6000000)),
                    ),
                )
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Atas / Bawah: ganti channel",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE2E8F0),
            )
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val compact = maxWidth < 480.dp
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

                    OutlinedButton(
                        onClick = onPrevious,
                        enabled = canSwitchChannel,
                        modifier = controlModifier,
                    ) {
                        Text(
                            text = if (compact) "‹" else "▲ Sebelumnya",
                            maxLines = 1,
                        )
                    }

                    Button(
                        onClick = onBackToList,
                        modifier = controlModifier.focusRequester(controlsFocusRequester),
                    ) {
                        Text(
                            text = if (compact) "Daftar" else "Daftar Channel",
                            maxLines = 1,
                        )
                    }

                    OutlinedButton(
                        onClick = onNext,
                        enabled = canSwitchChannel,
                        modifier = controlModifier,
                    ) {
                        Text(
                            text = if (compact) "›" else "Berikutnya ▼",
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
