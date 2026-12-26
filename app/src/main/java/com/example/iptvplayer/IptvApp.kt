package com.example.iptvplayer

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class AppScreen {
    Setup,
    Browser,
    Player,
}

@Composable
fun IptvApp(storage: PlaylistStorage) {
    val repository = remember { PlaylistRepository() }
    val scope = rememberCoroutineScope()

    var savedUrl by remember { mutableStateOf(storage.getPlaylistUrl()) }
    var urlInput by remember { mutableStateOf(savedUrl.orEmpty()) }
    var playlist by remember { mutableStateOf<Playlist?>(null) }
    var screen by remember {
        mutableStateOf(if (savedUrl == null) AppScreen.Setup else AppScreen.Browser)
    }
    var selectedChannelId by remember { mutableStateOf<Int?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadPlaylist(rawUrl: String) {
        if (isLoading) return

        val url = rawUrl.trim()
        val validationError = validatePlaylistUrl(url)
        if (validationError != null) {
            errorMessage = validationError
            return
        }

        isLoading = true
        errorMessage = null
        scope.launch {
            try {
                val loadedPlaylist = repository.load(url)
                playlist = loadedPlaylist
                savedUrl = url
                urlInput = url
                storage.savePlaylistUrl(url)
                selectedChannelId = null
                screen = AppScreen.Browser
            } catch (e: PlaylistException) {
                errorMessage = e.message ?: "Gagal memuat playlist."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = "Terjadi kesalahan saat memuat playlist."
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        val initialUrl = savedUrl
        if (initialUrl != null) {
            loadPlaylist(initialUrl)
        }
    }

    BackHandler(enabled = screen == AppScreen.Setup && playlist != null) {
        errorMessage = null
        screen = AppScreen.Browser
    }

    when (screen) {
        AppScreen.Setup -> SetupScreen(
            url = urlInput,
            onUrlChange = {
                urlInput = it
                if (errorMessage != null) errorMessage = null
            },
            isLoading = isLoading,
            errorMessage = errorMessage,
            canCancel = playlist != null,
            onSubmit = { loadPlaylist(urlInput) },
            onCancel = {
                errorMessage = null
                screen = AppScreen.Browser
            },
        )

        AppScreen.Browser -> {
            val currentPlaylist = playlist
            if (currentPlaylist == null) {
                BrowserStatusScreen(
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onRetry = { loadPlaylist(savedUrl ?: urlInput) },
                    onEditUrl = {
                        urlInput = savedUrl.orEmpty()
                        errorMessage = null
                        screen = AppScreen.Setup
                    },
                )
            } else {
                ChannelBrowserScreen(
                    playlist = currentPlaylist,
                    selectedChannelId = selectedChannelId,
                    onChannelClick = { channel ->
                        Log.d(
                            "IptvApp",
                            "Channel diklik: id=${channel.id}, nama=${channel.name} -> buka Player",
                        )
                        selectedChannelId = channel.id
                        screen = AppScreen.Player
                    },
                    onEditUrl = {
                        urlInput = savedUrl.orEmpty()
                        errorMessage = null
                        screen = AppScreen.Setup
                    },
                )
            }
        }

        AppScreen.Player -> {
            val currentPlaylist = playlist
            val currentChannel = currentPlaylist?.channels?.firstOrNull { it.id == selectedChannelId }

            if (currentPlaylist == null || currentChannel == null) {
                LaunchedEffect(Unit) {
                    selectedChannelId = null
                    screen = AppScreen.Browser
                }
            } else {
                val orderedChannels = currentPlaylist.orderedChannels
                val currentIndex = orderedChannels
                    .indexOfFirst { it.id == currentChannel.id }
                    .coerceAtLeast(0)

                PlayerScreen(
                    channel = currentChannel,
                    channelNumber = currentIndex + 1,
                    channelCount = orderedChannels.size,
                    storage = storage,
                    onPrevious = {
                        if (orderedChannels.size > 1) {
                            val previousIndex =
                                (currentIndex - 1 + orderedChannels.size) % orderedChannels.size
                            selectedChannelId = orderedChannels[previousIndex].id
                        }
                    },
                    onNext = {
                        if (orderedChannels.size > 1) {
                            val nextIndex = (currentIndex + 1) % orderedChannels.size
                            selectedChannelId = orderedChannels[nextIndex].id
                        }
                    },
                    onBackToList = {
                        screen = AppScreen.Browser
                    },
                )
            }
        }
    }
}

@Composable
private fun SetupScreen(
    url: String,
    onUrlChange: (String) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    canCancel: Boolean,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    val urlFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        urlFocusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0B1220), Color(0xFF050812)),
                ),
            )
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 40.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
        ) {
            Text(
                text = "IPTV Player",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF8FAFC),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Masukkan URL playlist M3U. Playlist akan disimpan di perangkat ini.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFCBD5E1),
            )
            Spacer(Modifier.height(32.dp))
            Text(
                text = "URL Playlist M3U",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE2E8F0),
            )
            Spacer(Modifier.height(10.dp))
            PlaylistUrlField(
                value = url,
                onValueChange = onUrlChange,
                onSubmit = onSubmit,
                isError = errorMessage != null,
                modifier = Modifier.focusRequester(urlFocusRequester),
            )
            if (errorMessage != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFFCA5A5),
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvButton(
                    text = if (isLoading) "Memuat playlist..." else "Simpan & Muat",
                    onClick = { if (!isLoading) onSubmit() },
                    enabled = !isLoading,
                    primary = true,
                )
                if (canCancel) {
                    TvButton(
                        text = "Batal",
                        onClick = { if (!isLoading) onCancel() },
                        enabled = !isLoading,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Tekan OK pada kolom URL untuk mengetik. Gunakan tombol atas/bawah untuk berpindah fokus.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF94A3B8),
            )
        }
    }
}

@Composable
private fun PlaylistUrlField(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    val fieldShape = RoundedCornerShape(12.dp)

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        enabled = true,
        singleLine = true,
        textStyle = TextStyle(
            color = Color(0xFFF8FAFC),
            fontSize = 18.sp,
        ),
        cursorBrush = SolidColor(Color(0xFF93C5FD)),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                focusManager.clearFocus()
                onSubmit()
            },
        ),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0F1A2B), fieldShape)
                    .border(
                        width = if (isFocused) 3.dp else 2.dp,
                        color = when {
                            isError -> Color(0xFFF87171)
                            isFocused -> Color(0xFF93C5FD)
                            else -> Color(0xFF334155)
                        },
                        shape = fieldShape,
                    )
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = "https://contoh.com/playlist.m3u",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFF64748B),
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun BrowserStatusScreen(
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onEditUrl: () -> Unit,
) {
    val retryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            retryFocusRequester.requestFocus()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Playlist gagal dimuat",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF8FAFC),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFFFCA5A5),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvButton(
                        text = "Coba Lagi",
                        onClick = onRetry,
                        modifier = Modifier.focusRequester(retryFocusRequester),
                        primary = true,
                    )
                    TvButton(
                        text = "Ubah URL",
                        onClick = onEditUrl,
                    )
                }
            }
        } else {
            Text(
                text = if (isLoading) "Memuat playlist..." else "Menyiapkan playlist...",
                style = MaterialTheme.typography.titleLarge,
                color = Color(0xFFE2E8F0),
            )
        }
    }
}

@Composable
private fun ChannelBrowserScreen(
    playlist: Playlist,
    selectedChannelId: Int?,
    onChannelClick: (Channel) -> Unit,
    onEditUrl: () -> Unit,
) {
    val firstChannelId = playlist.orderedChannels.first().id
    val firstChannelFocusRequester = remember { FocusRequester() }

    LaunchedEffect(firstChannelId) {
        withFrameNanos { }
        firstChannelFocusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp)
                .padding(top = 28.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Daftar Channel",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF8FAFC),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${playlist.channelCount} channel • ${playlist.groups.size} kategori",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF94A3B8),
                    )
                }
                TvButton(
                    text = "Ubah URL",
                    onClick = onEditUrl,
                )
            }
            Spacer(Modifier.height(20.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 32.dp),
            ) {
                playlist.groups.forEach { group ->
                    item(key = "header-${group.name}") {
                        CategoryHeader(
                            name = group.name,
                            channelCount = group.channels.size,
                        )
                    }
                    items(
                        items = group.channels,
                        key = { channel -> "channel-${channel.id}" },
                    ) { channel ->
                        ChannelCard(
                            channel = channel,
                            isCurrent = channel.id == selectedChannelId,
                            onClick = { onChannelClick(channel) },
                            modifier = if (channel.id == firstChannelId) {
                                Modifier.focusRequester(firstChannelFocusRequester)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryHeader(
    name: String,
    channelCount: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(22.dp)
                .background(Color(0xFF60A5FA), RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFBFDBFE),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$channelCount channel",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8),
        )
    }
}

@Composable
private fun ChannelCard(
    channel: Channel,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val containerColor = when {
        isPressed -> Color(0xFF1D4ED8)
        isFocused -> Color(0xFF2563EB)
        isCurrent -> Color(0xFF132A4F)
        else -> Color(0xFF0F1A2B)
    }
    val contentColor = if (isFocused || isPressed) Color.White else Color(0xFFE2E8F0)
    val borderColor = when {
        isFocused -> Color(0xFFDBEAFE)
        isCurrent -> Color(0xFF60A5FA)
        else -> Color(0xFF1E293B)
    }
    val borderWidth = if (isFocused) 3.dp else 1.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor, cardShape)
            .border(borderWidth, borderColor, cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (isCurrent) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Sedang diputar",
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = if (isCurrent) "▶" else "›",
            style = MaterialTheme.typography.titleLarge,
            color = contentColor,
        )
    }
}
